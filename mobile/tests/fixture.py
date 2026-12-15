"""Localhost-only browser fixture with a disposable database. Use a dynamic port."""
import os
import subprocess
import sys
from threading import Thread
import tempfile
from pathlib import Path
from werkzeug.serving import make_server

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'app'))
from relay import create_app

with tempfile.TemporaryDirectory() as tmp:
    server = make_server('127.0.0.1', 0, lambda env, start: [], threaded=True)
    origin = f'http://127.0.0.1:{server.server_port}'
    server.app = create_app(Path(tmp) / 'local.sqlite', 'fixture-secret', 'fixture-only', origin)
    thread = Thread(target=server.serve_forever, daemon=True)
    thread.start()
    try:
        script = 'field.cjs' if '--field' in sys.argv else 'create.cjs' if '--create' in sys.argv else 'mobile.cjs'
        result = subprocess.run(['node', str(Path(__file__).with_name(script))],
                                env=dict(os.environ, RELAY_FIXTURE_ORIGIN=origin))
    finally:
        server.shutdown()
        thread.join()
        server.server_close()
    sys.exit(result.returncode)
