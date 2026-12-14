Disclaimer: 100% vibed to show off the issue in a concise manner. I of course reviewed it and I think it shows the issue neatly

Issue being:

The `SETTINGS_HEADER_TABLE_SIZE` is being acknowledged but not actioned.

https://www.rfc-editor.org/rfc/rfc7541.html#section-4.2

After acknowledging a reduction, the next header block must start with an HPACK
Dynamic Table Size Update. Related fix: https://github.com/http4s/http4s/pull/8078.

---

This reproduces missing SETTINGS propagation in published http4s **0.23.39**.

Requires Scala CLI and [`nghttp`](https://nghttp2.org/documentation/nghttp.1.html),
a standard HTTP/2 client included in nghttp2. On macOS:

```sh
brew install nghttp2
```

Start the ordinary Ember HTTP/2 server in one terminal:

```sh
scala-cli run Server.scala --server=false
```

In another terminal, perform a GET with the client's HPACK table disabled:

```sh
nghttp -v --header-table-size=0 http://127.0.0.1:8080/
```

This is an ordinary `GET /` with one HTTP/2 setting: a permitted dynamic-table
size of zero. The client handles all framing, acknowledgments, and HPACK decoding.

The verbose trace shows the server acknowledging SETTINGS, followed by the client
rejecting its response:

```text
recv SETTINGS frame ...
          ; ACK
send GOAWAY frame ...
          (last_stream_id=0, error_code=COMPRESSION_ERROR(0x09), ...)
Some requests were not processed. total=1, processed=0
```

[RFC 9113 §4.3.1, Compression State](https://www.rfc-editor.org/rfc/rfc9113.html#section-4.3.1)
requires a connection error of type `COMPRESSION_ERROR` when the next header block
after an acknowledged table-size reduction does not start with the required
Dynamic Table Size Update. This is the failure reproduced above.

Look for `COMPRESSION_ERROR` in the trace; nghttp exits zero even for this failed
request. For a successful control using the default table size:

```sh
nghttp http://127.0.0.1:8080/
```

This prints `ok`. With the fix, the same GET with `--header-table-size=0` also
returns HTTP 200 and `ok` instead of a compression error.

To demonstrate a local fix, change the dependency version in `Server.scala` to
your fixed build, restart the server, and repeat the same GET. If you used sbt's
`publishLocal`, add `--repository ivy2Local` to the Scala CLI command.
