"""Cat Relay server. Each deployment serves one invitation-only group."""
import base64
import binascii
import hashlib
import io
import json
import math
import os
import secrets
import sqlite3
import time
from contextlib import closing
from collections import deque
from pathlib import Path
from threading import Lock

from flask import Flask, abort, g, jsonify, redirect, render_template, request, send_file, session
from tags import FIRST_TAGS, init_tags
from PIL import Image, ImageOps, UnidentifiedImageError
from werkzeug.exceptions import HTTPException
from werkzeug.security import check_password_hash, generate_password_hash

ROOT = Path(__file__).resolve().parent
NESTS = tuple(FIRST_TAGS)
SCORES = dict(water=5, clean=8, feed=5, watch=3, hinge=6, bedding=10, rain=6, repair=15)
JPEG = 'data:image/jpeg;base64,'
SCHEMA = """
CREATE TABLE IF NOT EXISTS actions (
 id INTEGER PRIMARY KEY, nest TEXT NOT NULL, owner TEXT NOT NULL, name TEXT NOT NULL,
 kind TEXT NOT NULL, message TEXT NOT NULL, at INTEGER NOT NULL, points INTEGER NOT NULL,
 op TEXT NOT NULL, digest TEXT NOT NULL, photo BLOB, UNIQUE(owner,op));
CREATE INDEX IF NOT EXISTS timeline ON actions(nest,at DESC);
CREATE TABLE IF NOT EXISTS claims(nest TEXT PRIMARY KEY,owner TEXT,name TEXT);
CREATE TABLE IF NOT EXISTS members(visitor TEXT PRIMARY KEY, joined_at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS accounts (
 username TEXT PRIMARY KEY, password_hash TEXT NOT NULL, visitor TEXT NOT NULL UNIQUE);
CREATE TABLE IF NOT EXISTS home_details (
 id INTEGER PRIMARY KEY, cats TEXT NOT NULL DEFAULT '', archived INTEGER NOT NULL DEFAULT 0);
CREATE TABLE IF NOT EXISTS homes (
 id INTEGER PRIMARY KEY, owner TEXT NOT NULL, op TEXT NOT NULL, digest TEXT NOT NULL,
 title TEXT NOT NULL, area TEXT NOT NULL, description TEXT NOT NULL, directions TEXT NOT NULL,
 point TEXT, photo BLOB NOT NULL, placed INTEGER NOT NULL, created INTEGER NOT NULL,
 revision INTEGER NOT NULL DEFAULT 1, UNIQUE(owner, op));
"""


def clean_photo(value):
    if not value:
        return None
    if not isinstance(value, str) or not value.startswith(JPEG):
        abort(400)
    try:
        data = base64.b64decode(value[len(JPEG):], validate=True)
        with Image.open(io.BytesIO(data), formats=['JPEG']) as src:
            if max(src.size) > 1600 or src.width * src.height > 2000000:
                abort(413)
            image = ImageOps.exif_transpose(src).convert('RGB')
            image.thumbnail((1000, 1000))
            out = io.BytesIO()
            image.info.clear()
            image.save(out, 'JPEG', quality=82, optimize=True)
            return out.getvalue()
    except (ValueError, OSError, SyntaxError, binascii.Error, Image.DecompressionBombError, UnidentifiedImageError):
        abort(400)


def text_field(body, name, maximum):
    val = body.get(name)
    if not isinstance(val, str) or not 0 < len(val.strip()) <= maximum:
        abort(400)
    if any(ord(c) < 32 and c not in '\n\r' or 0xD800 <= ord(c) <= 0xDFFF for c in val):
        abort(400)
    return val.strip()


def read_point(value):
    if value is None:
        return None
    if not isinstance(value, dict):
        abort(400)
    coords = {}
    for key, low, high in [('lat', -90, 90), ('lng', -180, 180), ('accuracy', 0, 40075000)]:
        number = value.get(key)
        if type(number) not in (int, float) or not low <= number <= high or not math.isfinite(number):
            abort(400)
        coords[key] = round(number, 5 if key != 'accuracy' else 1)
    # Old browser fixes have no crs field. Do not relabel a map selection as GPS.
    crs = value.get('crs', 'WGS84')
    if crs not in ('WGS84', 'GCJ02'):
        abort(400)
    return json.dumps(dict(coords, crs=crs))


def create_app(dbfile, secret, invite, origin):
    app = Flask(__name__, static_folder='static')
    app.config.update(SECRET_KEY=secret, SESSION_COOKIE_NAME='__Host-catrelay',
                      SESSION_COOKIE_SECURE=True, SESSION_COOKIE_HTTPONLY=True,
                      SESSION_COOKIE_SAMESITE='Lax', MAX_CONTENT_LENGTH=1200000,
                      PERMANENT_SESSION_LIFETIME=60*60*24*30, SESSION_REFRESH_EACH_REQUEST=False,
                      SEND_FILE_MAX_AGE_DEFAULT=3600)
    with closing(sqlite3.connect(dbfile)) as con:
        con.execute('PRAGMA journal_mode=WAL')
        con.executescript(SCHEMA)
        init_tags(con)
        con.commit()

    # One closed pilot process; bound the amount of expensive password work.
    login_attempts = deque()
    login_lock = Lock()

    def db():
        if 'db' not in g:
            g.db = sqlite3.connect(dbfile, timeout=5)
            g.db.row_factory = sqlite3.Row
        return g.db

    @app.teardown_appcontext
    def close_db(_):
        if 'db' in g:
            g.db.close()

    @app.errorhandler(HTTPException)
    def error(e):
        return jsonify(error=e.code), e.code

    @app.after_request
    def private(resp):
        if request.endpoint != 'static':
            resp.headers['Cache-Control'] = 'private, no-store'
        # HTML form POSTs under no-referrer have opaque Origin in Chrome.
        resp.headers['Referrer-Policy'] = 'same-origin' if request.endpoint in ('login_page','lookup') else 'no-referrer'
        resp.headers['X-Content-Type-Options'] = 'nosniff'
        resp.headers['X-Robots-Tag'] = 'noindex, nofollow, noarchive'
        resp.headers['Content-Security-Policy'] = ("default-src 'self'; img-src 'self' data: blob:; "
            "style-src 'self' 'unsafe-inline'; object-src 'none'; base-uri 'none'; "
            "frame-ancestors 'none'; form-action 'self'")
        return resp

    @app.before_request
    def guard():
        if request.method == 'POST':
            if request.headers.get('Origin') != origin:
                abort(403)
            if request.endpoint in ('login_page','leave_page'):
                if request.mimetype != 'application/x-www-form-urlencoded':
                    abort(403)
                return
            if not request.is_json:
                abort(403)
            g.body = request.get_json()
            if not isinstance(g.body, dict):
                abort(400)
        if request.path.startswith('/api/') and request.endpoint not in ('join','login') and not is_member():
            abort(401)

    def is_member():
        visitor = session.get('visitor')
        return bool(visitor and db().execute('SELECT 1 FROM members WHERE visitor=?', (visitor,)).fetchone())

    def known(nest):
        if nest in NESTS:
            return True
        return bool(nest and db().execute(
            'SELECT 1 FROM homes WHERE id=? AND (placed=1 OR owner=?) AND CAST(id AS TEXT)=?',
            (nest, session.get('visitor'), nest)).fetchone())

    def home_data(row):
        number = str(row['id'])
        result = dict(number=number, title=row['title'], area=row['area'], description=row['description'],
                      photo=f"/api/homes/{number}/photo?v={row['revision']}", placed=bool(row['placed']),
                      mine=row['owner']==session['visitor'], revision=row['revision'],
                      created=row['created']*1000, cats=row['cats'] or '', archived=bool(row['archived']))
        if result['mine']:
            result.update(directions=row['directions'],point=json.loads(row['point']) if row['point'] else None)
        return result

    def directory():
        return [home_data(row) for row in db().execute(
            '''SELECT id, title, area, description, placed, owner, revision, directions, point,
                      created, cats, archived FROM homes LEFT JOIN home_details USING(id)
               WHERE placed=1 OR owner=? ORDER BY id DESC''', (session['visitor'],))]

    def check_care(nest):
        if nest not in NESTS and not db().execute(
                'SELECT 1 FROM homes WHERE CAST(id AS TEXT)=? AND placed=1', (nest,)).fetchone():
            abort(400)

    @app.get('/.well-known/assetlinks.json')
    def app_links():
        target = ROOT/'static'/'assetlinks.json'
        if not target.is_file():
            abort(404)
        return send_file(target,mimetype='application/json')

    @app.get('/')
    def lookup():
        number = request.args.get('code', '').strip()
        if known(number):
            return redirect('/nest/' + number)
        member = is_member()
        return render_template('entry.html', mode='lookup', invalid=bool(number), member=member,
                               homes=directory() if member else [])

    @app.get('/create')
    def create_page():
        number = request.args.get('edit')
        member = is_member()
        home = None
        if number:
            if not member:
                if known(number):
                    return redirect('/join?nest=' + number)
                abort(404)
            row = db().execute('''SELECT * FROM homes LEFT JOIN home_details USING(id)
                                  WHERE id=? AND owner=? AND coalesce(archived,0)=0''',
                               (number, session['visitor'])).fetchone()
            if not row:
                abort(404)
            home = home_data(row)
        return render_template('create.html', member=member, home=home)

    def resolve_tag(slug):
        row = db().execute('SELECT nest FROM tags WHERE slug=?', (slug,)).fetchone()
        if row is None or not known(row['nest']):
            abort(404)
        return row['nest']

    @app.get('/n/<slug>')
    def tagged(slug):
        return redirect('/nest/' + resolve_tag(slug))

    @app.get('/api/resolve/<slug>')
    def resolve(slug):
        return jsonify(number=resolve_tag(slug))

    @app.get('/join')
    def invitation():
        nest = request.args.get('nest')
        return render_template('entry.html', mode='join', home=request.args.get('home')=='1',
                               nest=nest if known(nest) else NESTS[0])

    @app.get('/nest/<nest>')
    def page(nest):
        if not known(nest):
            abort(404)
        if not is_member():
            return render_template('entry.html', mode='guest', nest=nest)
        return send_file(ROOT/'index.html')

    @app.post('/api/join')
    def join():
        token = text_field(g.body, 'invite', 80)
        if not secrets.compare_digest(token.encode(), invite.encode()):
            abort(403)
        if 'visitor' not in session:
            session.permanent = True
            session['visitor'] = secrets.token_hex(16)
        with db() as con:
            con.execute('INSERT OR IGNORE INTO members VALUES (?,?)', (session['visitor'], int(time.time())))
        return jsonify(ok=True)

    def authenticate(body):
        username = text_field(body, 'username', 32).casefold()
        password = body.get('password')
        if (not isinstance(password, str) or not 8 <= len(password) <= 128 or
                not password.strip() or any(0xD800 <= ord(c) <= 0xDFFF for c in password)
                or any(c.isspace() for c in username) or len(username) > 32):
            abort(400)
        now = time.monotonic()
        with login_lock:
            while login_attempts and now-login_attempts[0][0] > 60:
                login_attempts.popleft()
            if len(login_attempts) >= 60 or sum(name == username for _,name in login_attempts) >= 8:
                abort(429)
            login_attempts.append((now,username))
        con = db()
        row = con.execute('SELECT visitor,password_hash FROM accounts WHERE username=?',(username,)).fetchone()
        if row:
            if not check_password_hash(row['password_hash'],password):
                abort(401)
            visitor = row['visitor']
        else:
            token = body.get('invite')
            if not token:
                abort(401)
            supplied = text_field(body,'invite',80)
            if not secrets.compare_digest(supplied.encode(),invite.encode()):
                abort(403)
            encoded = generate_password_hash(password, method='scrypt')
            # An invitation-only browser can claim its own existing history once.
            visitor = session.get('visitor') if is_member() else None
            with con:
                con.execute('BEGIN IMMEDIATE')
                if visitor is None or con.execute('SELECT 1 FROM accounts WHERE visitor=?',(visitor,)).fetchone():
                    visitor = secrets.token_hex(16)
                if con.execute('SELECT 1 FROM accounts WHERE username=?',(username,)).fetchone():
                    abort(409)
                con.execute('INSERT OR IGNORE INTO members VALUES (?,?)',(visitor,int(time.time())))
                con.execute('INSERT INTO accounts VALUES (?,?,?)',(username,encoded,visitor))
        session.clear()
        session.permanent = True
        session['visitor'] = visitor
        session['username'] = username
        return dict(ok=True,username=username,created=row is None)

    @app.post('/api/login')
    def login():
        return jsonify(authenticate(g.body))

    @app.post('/api/logout')
    def logout():
        session.clear()
        return jsonify(ok=True)

    @app.route('/login',methods=['GET','POST'])
    def login_page():
        nest = request.args.get('nest','')
        destination = '/nest/'+nest if known(nest) else '/'
        status, notice = 200, ''
        if request.method == 'POST':
            try:
                authenticate(request.form)
            except HTTPException as e:
                status = e.code
                notice = {400:'账号不能含空格，密码需要 8 到 128 个字符。',
                          401:'请核对账号和密码。第一次注册请同时填写试拍邀请。',
                          403:'请核对单独收到的试拍邀请。',
                          409:'账号已注册，请重新登录。',
                          429:'尝试次数较多，过一分钟再试。'}.get(status,'请稍后再试。')
            else:
                return redirect(destination,code=303)
        return render_template('entry.html',mode='login',back=destination,
                               notice=notice,member=is_member()),status

    @app.post('/leave')
    def leave_page():
        session.clear()
        return redirect('/',code=303)

    @app.get('/api/state')
    def state():
        viewer = session['visitor']
        db().execute('BEGIN')
        homes = directory()
        visible = set(NESTS) | {h['number'] for h in homes}
        rows = db().execute("""SELECT id,nest,owner,name,kind,message,at,points,photo IS NOT NULL AS has_image
            FROM actions ORDER BY id DESC""").fetchall()
        carry = sum(r['points'] for r in rows if r['owner']==viewer and r['nest'] not in visible)
        records = [dict(id=r['id'], nest=r['nest'], by=r['name'], type=r['kind'], note=r['message'],
                        at=r['at'], points=r['points'], mine=r['owner']==viewer,
                        avatar=int(r['owner'][:4], 16)%24,
                        photo=f"/api/photo/{r['id']}" if r['has_image'] else '')
                   for r in rows if r['nest'] in visible]
        claims = {r['nest']:dict(by=r['name'],mine=r['owner']==viewer)
                  for r in db().execute('SELECT * FROM claims') if r['nest'] in visible}
        return jsonify(actions=records, claims=claims, homes=homes, archivedPoints=carry,
                       username=session.get('username',''))

    @app.get('/api/homes/<number>/photo')
    def home_photo(number):
        row = db().execute('SELECT photo FROM homes WHERE id=? AND (placed=1 OR owner=?)',
                           (number, session['visitor'])).fetchone()
        if not row:
            abort(404)
        return send_file(io.BytesIO(row['photo']), mimetype='image/jpeg', conditional=False)

    @app.get('/api/homes/<number>/tag')
    def home_tag(number):
        row = db().execute('''SELECT tags.slug FROM tags JOIN homes ON tags.nest=CAST(homes.id AS TEXT)
            WHERE tags.nest=? AND homes.owner=? AND placed=1''', (number,session['visitor'])).fetchone()
        if not row:
            abort(404)
        return jsonify(url=origin + '/n/' + row['slug'])

    @app.post('/api/homes/<number>/replace-tag')
    @app.post('/api/homes/<number>/archive')
    def manage_home(number):
        archive = request.path.endswith('/archive')
        with db() as con:
            con.execute('BEGIN IMMEDIATE')
            row = con.execute('''SELECT revision,placed,archived FROM homes LEFT JOIN home_details USING(id)
                                 WHERE CAST(id AS TEXT)=? AND owner=?''',(number,session['visitor'])).fetchone()
            if row is None:
                abort(404)
            if (type(g.body.get('revision')) is not int or row['revision'] != g.body['revision']
                    or row['archived'] or (not row['placed'] and not archive)):
                abort(409)
            revision = row['revision']+1
            if archive:
                con.execute('UPDATE homes SET placed=0,revision=? WHERE id=?',(revision,number))
                con.execute('''INSERT INTO home_details(id,archived) VALUES (?,1)
                               ON CONFLICT(id) DO UPDATE SET archived=1''',(number,))
                con.execute('DELETE FROM tags WHERE nest=?',(number,))
                con.execute('DELETE FROM claims WHERE nest=?',(number,))
                return jsonify(number=number,revision=revision,archived=True)
            slug = secrets.token_hex(9)
            if not con.execute('UPDATE tags SET slug=? WHERE nest=?',(slug,number)).rowcount:
                abort(404)
            con.execute('UPDATE homes SET revision=? WHERE id=?',(revision,number))
            return jsonify(url=origin+'/n/'+slug,revision=revision)

    @app.post('/api/homes')
    def save_home():
        body, owner = g.body, session['visitor']
        number = body.get('number')
        if number is not None and (not isinstance(number,str) or not number.isascii()
                or not number.isdigit() or number.startswith('0') or len(number)>12):
            abort(400)
        if type(body.get('placed')) is not bool:
            abort(400)
        placed = body['placed']
        title = text_field(body,'title',24)
        area = text_field(body,'area',36) if placed or body.get('area') else ''
        description = text_field(body,'description',120) if body.get('description') else ''
        directions = text_field(body,'directions',100) if body.get('directions') else ''
        cats = text_field(body,'cats',120) if body.get('cats','') != '' else ''
        point = read_point(body.get('point'))
        photo = clean_photo(body.get('photo'))
        fields = (title,area,description,directions,point,placed)
        digest = hashlib.sha256(json.dumps(fields+(cats,) if cats else fields).encode() + (photo or b'')).hexdigest()
        with db() as con:
            con.execute('BEGIN IMMEDIATE')
            if number is None:
                op = text_field(body,'op',64)
                if not photo:
                    abort(400)
                old = con.execute('SELECT id,digest FROM homes WHERE owner=? AND op=?',(owner,op)).fetchone()
                if old:
                    if old['digest'] != digest:
                        abort(409)
                    return jsonify(number=str(old['id']),duplicate=True)
                if con.execute('SELECT count(*) FROM homes').fetchone()[0] >= 500:
                    abort(507)
                next_id = con.execute('SELECT coalesce(max(id),?) + 1 FROM homes',(int(max(NESTS)),)).fetchone()[0]
                number = str(next_id)
                con.execute('''INSERT INTO homes
                    (id,owner,op,digest,title,area,description,directions,point,placed,photo,created)
                    VALUES(?,?,?,?,?,?,?,?,?,?,?,?)''',
                    (next_id,owner,op,digest,*fields,photo,int(time.time())))
            else:
                current = con.execute('''SELECT revision,placed,archived FROM homes LEFT JOIN home_details USING(id)
                                         WHERE id=? AND owner=?''',
                                      (number,owner)).fetchone()
                if not current:
                    abort(404)
                if (type(body.get('revision')) is not int or current['revision'] != body['revision']
                        or current['archived'] or (current['placed'] and not placed)):
                    abort(409)
                con.execute('''UPDATE homes SET title=?,area=?,description=?,directions=?,point=?,
                    placed=?,photo=coalesce(?,photo),revision=revision+1 WHERE id=?''', (*fields,photo,number))
            if 'cats' in body:
                con.execute('''INSERT INTO home_details(id,cats) VALUES (?,?)
                               ON CONFLICT(id) DO UPDATE SET cats=excluded.cats''',(number,cats))
            if placed:
                con.execute('INSERT INTO tags(nest,slug) VALUES(?,?) ON CONFLICT(nest) DO NOTHING',
                            (number,secrets.token_hex(9)))
        return jsonify(number=number,duplicate=False,revision=body['revision']+1 if body.get('number') else 1), 200 if body.get('number') else 201

    @app.get('/api/photo/<int:row_id>')
    def photo(row_id):
        row = db().execute('SELECT nest,photo FROM actions WHERE id=? AND photo IS NOT NULL',(row_id,)).fetchone()
        if not row or not known(row['nest']):
            abort(404)
        return send_file(io.BytesIO(row['photo']), mimetype='image/jpeg', conditional=False)

    @app.post('/api/claim')
    def claim():
        body, who = g.body, session['visitor']
        nest = text_field(body, 'nest', 12)
        with db() as con:
            con.execute('BEGIN IMMEDIATE')
            check_care(nest)
            if body.get('withdraw') is True:
                con.execute('DELETE FROM claims WHERE nest=? AND owner=?',(nest,who))
            else:
                con.execute('INSERT OR IGNORE INTO claims VALUES(?,?,?)',(nest,who,text_field(body,'by',12)))
            row = con.execute('SELECT owner FROM claims WHERE nest=?',(nest,)).fetchone()
            if row and row['owner'] != who:
                abort(409)
        return jsonify(ok=True)

    @app.post('/api/action')
    def action():
        body, who = g.body, session['visitor']
        nest, kind = text_field(body,'nest',12), text_field(body,'type',15)
        check_care(nest)
        if kind not in SCORES:
            abort(400)
        name, msg, op = text_field(body,'by',12), text_field(body,'note',100), text_field(body,'op',64)
        raw = body.get('photo','')
        if not isinstance(raw,str):
            abort(400)
        digest = hashlib.sha256('\0'.join((nest,kind,name,msg,raw)).encode()).hexdigest()
        now = int(time.time()*1000)
        con = db()
        if con.execute('SELECT count(*) FROM actions WHERE owner=? AND at>?',(who,now-60000)).fetchone()[0] >= 12:
            abort(429)
        image = clean_photo(raw)
        with con:
            con.execute('BEGIN IMMEDIATE')
            check_care(nest)
            old = con.execute("""SELECT id,digest FROM actions WHERE owner=?
                AND (op=? OR (digest=? AND at>?)) ORDER BY (op=?) DESC LIMIT 1""",
                (who,op,digest,now-60000,op)).fetchone()
            if old:
                if old['digest'] != digest:
                    abort(409)
                return jsonify(id=old['id'],duplicate=True,points=0)
            if con.execute('SELECT count(*) FROM actions').fetchone()[0] >= 500:
                abort(507)
            recent = con.execute("""SELECT 1 FROM actions WHERE owner=? AND nest=? AND kind=?
                                 AND points>0 AND at>? LIMIT 1""",(who,nest,kind,now-600000)).fetchone()
            points = 0 if recent else SCORES[kind]
            result = con.execute("""INSERT INTO actions(nest,owner,name,kind,message,at,points,op,digest,photo)
                VALUES (?,?,?,?,?,?,?,?,?,?)""",(nest,who,name,kind,msg,now,points,op,digest,image))
        return jsonify(id=result.lastrowid, duplicate=False, points=points), 201

    return app


if __name__ == '__main__':
    from waitress import serve
    from urllib.parse import urlsplit
    origin = os.environ['RELAY_ORIGIN']
    url = urlsplit(origin)
    if (url.scheme != 'https' or not url.hostname or url.username is not None
            or origin != 'https://' + url.netloc):
        raise SystemExit('RELAY_ORIGIN requires an HTTPS origin without path or trailing slash')
    if len(os.environ['RELAY_SIGN']) < 32 or not 12 <= len(os.environ['RELAY_INVITE']) <= 80:
        raise SystemExit('Provide a private signing secret and a separate invitation')
    app = create_app(os.environ['RELAY_DB'], os.environ['RELAY_SIGN'],
                     os.environ['RELAY_INVITE'], origin)
    serve(app, host=os.environ.get('RELAY_BIND','127.0.0.1'),
          port=int(os.environ.get('RELAY_PORT','8080')),threads=4,connection_limit=64,
          max_request_body_size=1250000,channel_timeout=30,expose_tracebacks=False)
