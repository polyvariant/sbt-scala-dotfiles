ThisBuild / tlBaseVersion := "0.3"
ThisBuild / organization := "org.polyvariant"
ThisBuild / organizationName := "Polyvariant"
ThisBuild / startYear := Some(2026)
ThisBuild / licenses := Seq(License.Apache2)
ThisBuild / developers := List(tlGitHubDev("kubukoz", "Jakub Kozłowski"))

ThisBuild / githubWorkflowPublishTargetBranches := Seq(
  RefPredicate.Equals(Ref.Branch("main")),
  RefPredicate.StartsWith(Ref.Tag("v")),
)

ThisBuild / githubWorkflowJavaVersions := Seq(JavaSpec.temurin("17"))

val scala212 = "2.12.21"
val scala3 = "3.9.0"

// Every module is cross-built for sbt 1.x (Scala 2.12) and sbt 2.x (Scala 3). `core` shares the
// same axes as the plugins, so the plugins' `dependsOn(core)` always resolves to the in-build
// `core` for the Scala version being built.
ThisBuild / scalaVersion := scala212
ThisBuild / crossScalaVersions := Seq(scala212, scala3)
ThisBuild / tlJdkRelease := None
ThisBuild / tlFatalWarnings := false

ThisBuild / mergifyStewardConfig ~= (_.map(_.withMergeMinors(true)))

// Run every sbt plugin's scripted tests in CI, after the normal build.
ThisBuild / githubWorkflowBuildPostamble += WorkflowStep.Sbt(
  List(
    "filesPlugin/scripted",
    "hoconPlugin/scripted",
    "scalafixPlugin/scripted",
    "scalafmtPlugin/scripted",
  ),
  name = Some("Scripted tests"),
)

// sbt version each plugin artifact is compiled (and scripted-tested) against, per Scala version:
// the lowest sbt 1.x we support, and the first sbt 2.x on Scala 3.9.
lazy val pluginSettings = Seq(
  pluginCrossBuild / sbtVersion := {
    scalaBinaryVersion.value match {
      case "2.12" => "1.9.9"
      case _      => "2.1.0"
    }
  },
  scriptedLaunchOpts :=
    scriptedLaunchOpts.value ++
      Seq("-Xmx1024M", "-Dplugin.version=" + version.value),
  scriptedBufferLog := false,
)

lazy val core = project
  .settings(
    name := "scala-dotfiles-core",
    libraryDependencies ++= Seq(
      "com.typesafe" % "config" % "1.4.10",
      "org.scalameta" %% "munit" % "1.3.6" % Test,
    ),
    mimaPreviousArtifacts := Set.empty,
  )

// The most general plugin: maintain any files. The base every other plugin builds on.
lazy val filesPlugin = project
  .in(file("files"))
  .dependsOn(core)
  .settings(
    name := "sbt-scala-dotfiles-files",
    libraryDependencies ++= Seq(
      "org.scalameta" %% "munit" % "1.3.6" % Test
    ),
    pluginSettings,
    mimaPreviousArtifacts := Set.empty,
  )
  .enablePlugins(SbtPlugin)

// Maintain any HOCON files, on top of the generic files engine.
lazy val hoconPlugin = project
  .in(file("hocon"))
  .dependsOn(core, filesPlugin)
  .settings(
    name := "sbt-scala-dotfiles-hocon",
    libraryDependencies ++= Seq(
      "org.scalameta" %% "munit" % "1.3.6" % Test
    ),
    pluginSettings,
    mimaPreviousArtifacts := Set.empty,
  )
  .enablePlugins(SbtPlugin)

lazy val scalafixPlugin = project
  .in(file("scalafix"))
  // dependsOn filesPlugin (not just core) so `requires` can name ManagedFilesPlugin.
  .dependsOn(core, filesPlugin)
  .settings(
    name := "sbt-scala-dotfiles-scalafix",
    libraryDependencies ++= Seq(
      "org.scalameta" %% "munit" % "1.3.6" % Test
    ),
    addSbtPlugin("ch.epfl.scala" % "sbt-scalafix" % "0.14.10"),
    pluginSettings,
    mimaPreviousArtifacts := Set.empty,
  )
  .enablePlugins(SbtPlugin)

lazy val scalafmtPlugin = project
  .in(file("scalafmt"))
  .dependsOn(core, filesPlugin)
  .settings(
    name := "sbt-scala-dotfiles-scalafmt",
    libraryDependencies ++= Seq(
      "org.scalameta" %% "munit" % "1.3.6" % Test
    ),
    addSbtPlugin("org.scalameta" % "sbt-scalafmt" % "2.6.2"),
    pluginSettings,
    mimaPreviousArtifacts := Set.empty,
  )
  .enablePlugins(SbtPlugin)

lazy val root = project
  .in(file("."))
  .aggregate(core, filesPlugin, hoconPlugin, scalafixPlugin, scalafmtPlugin)
  .enablePlugins(NoPublishPlugin)
