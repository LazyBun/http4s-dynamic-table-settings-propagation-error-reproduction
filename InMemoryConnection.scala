package org.http4s.ember.core.h2

import cats.effect._
import cats.effect.std.{Queue, Semaphore}
import cats.syntax.all._
import com.comcast.ip4s._
import fs2.{Chunk, Pipe, Stream}
import fs2.concurrent.SignallingRef
import fs2.io.net.{Socket, SocketOption}
import org.typelevel.log4cats.noop.NoOpFactory
import scodec.bits.ByteVector

import scala.concurrent.duration._

private[h2] final case class InMemoryConnection(
    connection: H2Connection[IO],
    private val writes: Queue[IO, ByteVector],
) {
  def writtenFrames(count: Int): IO[List[H2Frame]] = {
    def decode(bytes: ByteVector): List[H2Frame] =
      H2Frame.RawFrame.fromByteVector(bytes).fold(List.empty[H2Frame]) { case (raw, rest) =>
        H2Frame.fromRaw(raw).fold(error => sys.error(s"Invalid frame: $error"), identity) :: decode(
          rest
        )
      }

    connection.writeLoop.compile.drain.background
      .use { _ =>
        Stream
          .fromQueueUnterminated(writes)
          .scan(ByteVector.empty)(_ ++ _)
          .map(decode)
          .find(_.size >= count)
          .compile
          .lastOrError
      }
      .timeout(5.seconds)
  }
}

private[h2] object InMemoryConnection {
  def create(settings: H2Frame.Settings): IO[InMemoryConnection] = {
    val defaults = H2Frame.Settings.ConnectionSettings.default
    val socketAddress: SocketAddress[IpAddress] = SocketAddress(ip"127.0.0.1", port"0")
    for {
      input <- Ref.of[IO, ByteVector](H2Frame.toByteVector(settings))
      recordedWrites <- Queue.unbounded[IO, ByteVector]
      streams <- Ref.of[IO, Map[Int, H2Stream[IO]]](Map.empty)
      state <- H2Connection.initState[IO](defaults, defaults.initialWindowSize)
      pendingReadCredit <- SignallingRef[IO, Int](0)
      writeWindow <- H2Connection.WriteWindow.init[IO](defaults.initialWindowSize)
      outgoing <- Queue.unbounded[IO, EncodableH2Frame]
      created <- Queue.unbounded[IO, Int]
      closed <- Queue.unbounded[IO, Int]
      hpack <- Hpack.create[IO](4096)
      lock <- Semaphore[IO](1)
      ack <- Deferred[IO, Either[Throwable, H2Frame.Settings.ConnectionSettings]]
      logger <- NoOpFactory[IO].fromClass(classOf[InMemoryConnection])
      socket = new Socket[IO] {
        def read(maxBytes: Int): IO[Option[Chunk[Byte]]] = input.modify { bytes =>
          val (head, tail) = bytes.splitAt(maxBytes.toLong)
          (tail, Option.when(head.nonEmpty)(Chunk.byteVector(head)))
        }
        def write(bytes: Chunk[Byte]): IO[Unit] = recordedWrites.offer(bytes.toByteVector)
        def readN(numBytes: Int): IO[Chunk[Byte]] = read(numBytes).map(_.getOrElse(Chunk.empty))
        def reads: Stream[IO, Byte] = Stream.repeatEval(read(8192)).unNoneTerminate.unchunks
        def writes: Pipe[IO, Byte, Nothing] = _.chunks.evalMap(write).drain
        def endOfInput: IO[Unit] = input.set(ByteVector.empty)
        def endOfOutput: IO[Unit] = IO.unit
        def isOpen: IO[Boolean] = IO.pure(true)
        def localAddress: IO[SocketAddress[IpAddress]] = IO.pure(socketAddress)
        def remoteAddress: IO[SocketAddress[IpAddress]] = IO.pure(socketAddress)
        def peerAddress: GenSocketAddress = socketAddress
        def address: GenSocketAddress = peerAddress
        def getOption[A](key: SocketOption.Key[A]): IO[Option[A]] = IO.pure(None)
        def setOption[A](key: SocketOption.Key[A], value: A): IO[Unit] = IO.unit
        def supportedOptions: IO[Set[SocketOption.Key[_]]] = IO.pure(Set.empty)
      }
    } yield InMemoryConnection(
      new H2Connection[IO](
        socketAddress,
        H2Connection.ConnectionType.Server,
        Duration.Inf,
        Duration.Inf,
        defaults,
        streams,
        state,
        pendingReadCredit,
        writeWindow,
        outgoing,
        created,
        closed,
        hpack,
        lock.permit,
        ack,
        ByteVector.empty,
        socket,
        logger,
      ),
      recordedWrites,
    )
  }
}
