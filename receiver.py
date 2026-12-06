import argparse
import hmac
import ipaddress
import json
import os
import tempfile
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path


class PortReceiver(BaseHTTPRequestHandler):
    timeout = 5

    def do_POST(self):
        if self.path != "/adb-port":
            self.send_error(404)
            return
        supplied = self.headers.get("Authorization", "").encode()
        if self.client_address[0] != self.server.peer or not hmac.compare_digest(supplied, self.server.auth):
            self.send_error(403)
            return

        try:
            length = int(self.headers.get("Content-Length", "0"))
            if not 1 <= length <= 64:
                raise ValueError()
            report = json.loads(self.rfile.read(length))
            port = report["port"]
            if type(port) is not int or not 1 <= port <= 65535:
                raise ValueError()
        except (ValueError, TypeError, KeyError, TimeoutError):
            self.send_error(400)
            return

        receipt = {
            "address": self.server.peer,
            "port": port,
            "received_at": datetime.now(timezone.utc).isoformat(),
        }
        with tempfile.NamedTemporaryFile(mode="w", dir=self.server.output.parent, delete=False) as stage:
            staged = Path(stage.name)
            try:
                json.dump(receipt, stage)
                stage.write("\n")
                stage.close()
                os.replace(staged, self.server.output)
            finally:
                staged.unlink(missing_ok=True)
        self.send_response(204)
        self.end_headers()
        print(json.dumps(receipt), flush=True)

    def log_message(self, *_):
        pass


def main():
    parser = argparse.ArgumentParser(description="Receive port reports from one Galaxy over Tailscale.")
    parser.add_argument("--bind", required=True, type=ipaddress.IPv4Address)
    parser.add_argument("--port", required=True, type=int)
    parser.add_argument("--peer", required=True, type=ipaddress.IPv4Address)
    parser.add_argument("--token-file", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    args = parser.parse_args()

    tailnet = ipaddress.IPv4Network("100.64.0.0/10")
    if args.bind not in tailnet or args.peer not in tailnet:
        parser.error("Bind and peer addresses must be Tailscale IPv4 addresses.")
    token = args.token_file.read_text().strip()
    if not token:
        parser.error("The token file is empty.")
    with HTTPServer((str(args.bind), args.port), PortReceiver) as server:
        server.peer = str(args.peer)
        server.auth = f"Bearer {token}".encode()
        server.output = args.output
        print(f"Listening on {args.bind}:{args.port} for {args.peer}", flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass


if __name__ == "__main__":
    main()
