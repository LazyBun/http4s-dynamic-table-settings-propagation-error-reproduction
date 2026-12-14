# /// script
# dependencies = ["h2==4.4.1"]
# ///

import socket
import sys

from h2.config import H2Configuration
from h2.connection import H2Connection
from h2.events import DataReceived, ResponseReceived, SettingsAcknowledged, StreamEnded
from h2.exceptions import ProtocolError
from h2.settings import SettingCodes


def main():
    table_size = int(sys.argv[1]) if len(sys.argv) > 1 else 0
    conn = H2Connection(config=H2Configuration(header_encoding="utf-8"))
    with socket.create_connection(("127.0.0.1", 8080), timeout=5) as sock:
        def receive():
            data = sock.recv(65536)
            if not data:
                raise EOFError("Server closed the connection")
            return conn.receive_data(data)

        conn.initiate_connection()
        conn.update_settings({SettingCodes.HEADER_TABLE_SIZE: table_size})
        sock.sendall(conn.data_to_send())
        acknowledged = 0
        # Wait for ACKs of both the initial SETTINGS and the table-size change.
        while acknowledged < 2:
            acknowledged += sum(isinstance(e, SettingsAcknowledged) for e in receive())
            sock.sendall(conn.data_to_send())
        print(f"SETTINGS acknowledged; decoder table limit: {conn.decoder.max_allowed_table_size}",
              flush=True)

        conn.send_headers(1, [
            (":method", "GET"), (":scheme", "http"),
            (":authority", "localhost:8080"), (":path", "/"),
        ], end_stream=True)
        sock.sendall(conn.data_to_send())
        while True:
            for event in receive():
                if isinstance(event, ResponseReceived):
                    print(f"HTTP {dict(event.headers)[':status']}")
                elif isinstance(event, DataReceived):
                    print(event.data.decode(), end="", flush=True)
                elif isinstance(event, StreamEnded):
                    return


try:
    main()
except ProtocolError as error:
    sys.exit(str(error))
