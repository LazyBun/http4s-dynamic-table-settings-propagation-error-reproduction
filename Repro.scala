//> using scala "2.13.18"
// Replace this version with your local build fix to see the resolution
//> using dep "org.http4s::http4s-ember-core:0.23.39"
//> using dep "org.typelevel::log4cats-noop:2.8.0"

package org.http4s.ember.core.h2

import cats.data.NonEmptyList
import cats.effect.{IO, IOApp}
import scodec.bits.ByteVector

object SettingsPropagationRepro extends IOApp.Simple {
  def run: IO[Unit] =
    for {
      fixture <- InMemoryConnection.create(
        H2Frame.Settings(0, false, List(H2Frame.Settings.SettingsHeaderTableSize(0)))
      )
      h2 = fixture.connection
      _ <- h2.readLoop
      state <- h2.state.get
      _ <- h2.offerFrame(
        EncodableH2Frame.Headers(
          1,
          None,
          endStream = true,
          endHeaders = true,
          NonEmptyList.one((":status", "200", false)),
        )
      )
      frames <- fixture.writtenFrames(2)
    } yield {
      assert(state.remoteSettings.tableSize.size == 0, "Connection did not accept table size 0")
      assert(frames.head == H2Frame.Settings.Ack, "Connection did not acknowledge SETTINGS")
      val block = frames(1) match {
        case headers: H2Frame.Headers => headers.headerBlock
        case other => sys.error(s"Expected response HEADERS, received $other")
      }
      println(s"Connection remembers table size: ${state.remoteSettings.tableSize.size}")
      println("SETTINGS acknowledged: yes")
      println(s"Expected HPACK: 2088 (size update 0, then :status 200); actual: ${block.toHex}")
      assert(block == ByteVector.fromValidHex("2088"), "SETTINGS was not propagated to HPACK")
    }
}
