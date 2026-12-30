"""Weather app: a tiny local web server for the files in static/.

    python app.py            start at http://127.0.0.1:8722
    python app.py --open     same, and open it in your browser

All weather data is fetched by the page itself, so this only serves files.
"""
import sys
import threading
import webbrowser
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

PORT = 8722
STATIC = Path(__file__).parent / "static"


class Handler(SimpleHTTPRequestHandler):
    extensions_map = {**SimpleHTTPRequestHandler.extensions_map,
                      ".js": "text/javascript", ".webmanifest": "application/manifest+json"}

    def end_headers(self):
        self.send_header("Cache-Control", "no-cache")
        super().end_headers()

    def log_message(self, *args):
        pass


def main():
    server = ThreadingHTTPServer(("127.0.0.1", PORT), partial(Handler, directory=str(STATIC)))
    url = f"http://127.0.0.1:{PORT}"
    print(f"Weather app running at {url} (Ctrl+C to stop)")
    if "--open" in sys.argv:
        threading.Timer(0.5, webbrowser.open, [url]).start()
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
