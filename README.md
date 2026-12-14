Disclaimer: 100% vibed to show off the Hpac issue in a concise manner. I of course reviewed it and I think it shows the issue neatly

---

This reproduces missing SETTINGS propagation in published http4s **0.23.39**.

From the repository root:

```sh
scala-cli run . --server=false
```

`Repro.scala` feeds a real SETTINGS frame requesting table size zero through
`H2Connection.readLoop`, then sends response headers through `writeLoop`.
`InMemoryConnection.scala` contains the connection and socket setup; no network
connection or server is started.

Expected output:

```text
Connection remembers table size: 0
SETTINGS acknowledged: yes
Expected HPACK: 2088 (size update 0, then :status 200); actual: 88
java.lang.AssertionError: assertion failed: SETTINGS was not propagated to HPACK
```

The assertion failure and nonzero exit code demonstrate the bug. The connection
accepts and acknowledges the setting, but its HPACK encoder omits the size update.
