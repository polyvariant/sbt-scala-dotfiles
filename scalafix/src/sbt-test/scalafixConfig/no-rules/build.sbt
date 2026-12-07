// The plugin is auto-applied, but this build declares no rules: sbt-scalafix's scalafixConfig
// must be left untouched (the plugin only wires it when a configuration declares rules).
ThisBuild / scalaVersion := "2.13.18"

lazy val root = project
  .in(file("."))
  .aggregate(a)

lazy val a = project

val checkNotWired =
  taskKey[Unit]("With no rules, scalafixConfig keeps sbt-scalafix's default (None)")
checkNotWired := {
  Seq(
    "root Compile" -> (Compile / scalafixConfig).value,
    "root Test" -> (Test / scalafixConfig).value,
    "a Compile" -> (a / Compile / scalafixConfig).value,
    "a Test" -> (a / Test / scalafixConfig).value,
  ).foreach { case (name, value) =>
    assert(value.isEmpty, s"$name / scalafixConfig should be None, was: $value")
  }
}
