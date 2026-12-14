//> using scala "2.13.18"
//> using dep "org.http4s::http4s-ember-server:0.23.39"

import cats.effect.{IO, IOApp}
import com.comcast.ip4s._
import org.http4s.{HttpApp, Response}
import org.http4s.ember.server.EmberServerBuilder

object Server extends IOApp.Simple {
  def run: IO[Unit] =
    EmberServerBuilder.default[IO]
      .withHost(ipv4"127.0.0.1")
      .withPort(port"8080")
      .withHttp2
      .withHttpApp(HttpApp[IO](_ => IO.pure(Response[IO]().withEntity("ok"))))
      .build
      .use(_ => IO.println("Listening on http://127.0.0.1:8080") *> IO.never)
}
