Disclaimer: 100% vibed to show off the issue in a concise manner. I of course reviewed it and I think it shows the issue neatly

Issue being:

The `SETTINGS_HEADER_TABLE_SIZE` is being acknowledged but not actioned.

https://www.rfc-editor.org/rfc/rfc7541.html#section-4.2

After acknowledging a reduction, the next header block must start with an HPACK
Dynamic Table Size Update. Related fix: https://github.com/http4s/http4s/pull/8078.

---

This reproduces missing SETTINGS propagation in published http4s **0.23.39**.

Requires Scala CLI and [uv](https://docs.astral.sh/uv/).

Start the ordinary Ember HTTP/2 server in one terminal:

```sh
scala-cli run Server.scala --server=false
```

In another terminal, run the Python HTTP/2 client:

```sh
uv run client.py
```

It advertises table size zero, waits for the server to acknowledge the setting,
then sends `GET /`. The client's HPACK decoder enforces the advertised limit.

Expected output:

```text
SETTINGS acknowledged; decoder table limit: 0
Error decoding header block: Encoder did not shrink table size to within the max
```

The nonzero exit code demonstrates the bug. For a successful control using the
default table size:

```sh
uv run client.py 4096
```

This prints `HTTP 200` and `ok`. Both examples use the public server API and
standard HTTP/2 traffic; no access to http4s internals is needed.
