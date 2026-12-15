"""One URI record per physical tag. Bindings change only via the host-side CLI."""
import argparse
import secrets
import sqlite3
from contextlib import closing
from urllib.parse import urlsplit


# Public routing identifiers, shared with the first set of print/encode files.
FIRST_TAGS = {
    '10364': 'hw9m3q2ck6pv',
    '10365': 'f4nt8ea6x3uk',
    '10366': 'sv5j9zd2y7gr',
}


def init_tags(con):
    con.execute('CREATE TABLE IF NOT EXISTS tags (nest TEXT PRIMARY KEY, slug TEXT NOT NULL UNIQUE)')
    con.executemany('INSERT INTO tags VALUES (?,?) ON CONFLICT(nest) DO NOTHING', FIRST_TAGS.items())


def uri_record(url):
    parsed = urlsplit(url)
    if (parsed.scheme != 'https' or not parsed.netloc or parsed.username or parsed.password
            or parsed.fragment or parsed.query or not parsed.path.startswith('/n/')):
        raise ValueError('Expected a clean HTTPS tag URL')
    payload = b'\x04' + url.removeprefix('https://').encode('utf-8')
    if len(payload) <= 255:
        return b'\xd1\x01' + bytes([len(payload)]) + b'U' + payload
    return b'\xc1\x01' + len(payload).to_bytes(4, 'big') + b'U' + payload


def main():
    parser = argparse.ArgumentParser(description='Manage the private rehearsal tag directory on the server.')
    parser.add_argument('command', choices=['show', 'replace'])
    parser.add_argument('nest', help='Existing published cat house number')
    parser.add_argument('--db', required=True)
    parser.add_argument('--expect-current', help='Current routing identifier, required for replacement')
    args = parser.parse_args()
    from pathlib import Path
    with closing(sqlite3.connect(Path(args.db).resolve().as_uri() + '?mode=rw', uri=True)) as con, con:
        if args.command == 'replace':
            result = con.execute('UPDATE tags SET slug=? WHERE nest=? AND slug=?',
                                 (secrets.token_hex(9), args.nest, args.expect_current))
            if result.rowcount != 1:
                parser.error('Current identifier does not match. No binding changed.')
        row = con.execute('SELECT slug FROM tags WHERE nest=?', (args.nest,)).fetchone()
        if not row:
            parser.error('Unknown binding')
        print(row[0])


if __name__ == '__main__':
    main()
