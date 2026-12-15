"""Disposable loopback demo. Never import this module from the production entrypoint."""
from pathlib import Path
import secrets
import sys
from tempfile import TemporaryDirectory

from werkzeug.serving import make_server

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT / "app"))
from relay import create_app


def demo_account():
    return dict(line.split("=", 1) for line in (ROOT/"demo.properties").read_text("ascii").splitlines() if line)


def demo_app(folder, origin):
    # A new empty directory is mandatory. Never seed a pre-existing database.
    db = Path(folder) / "demo.sqlite"
    db.touch(exist_ok=False)
    invite = secrets.token_urlsafe(24)
    app = create_app(db, secrets.token_hex(32), invite, origin)
    client = app.test_client()
    response = client.post("/api/login", base_url=origin, headers={"Origin":origin},
                           json=dict(demo_account(), invite=invite))
    if response.status_code != 200 or not response.json["created"]:
        raise RuntimeError("Could not initialize the local demo database")
    app.config["LOCAL_DEMO_ACCOUNT"] = demo_account()
    return app


if __name__ == "__main__":
    with TemporaryDirectory(prefix="cat-relay-") as folder:
        with make_server("127.0.0.1", 0, lambda env, start: [], threaded=True) as server:
            origin = f"http://127.0.0.1:{server.server_port}"
            server.app = demo_app(folder, origin)
            account = demo_account()
            print(f"体验登录  {origin}/login?nest=10364", flush=True)
            print(f"账号 {account['username']}   密码 {account['password']}   邀请留空", flush=True)
            print("仅本机。按 Ctrl+C 退出，临时数据库随之清理。", flush=True)
            try:
                server.serve_forever()
            except KeyboardInterrupt:
                pass
