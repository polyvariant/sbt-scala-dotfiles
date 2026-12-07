/*
 * Copyright 2026 Polyvariant
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.polyvariant.scaladotfiles.scalafix

import org.polyvariant.scaladotfiles.files.FileManager
import org.polyvariant.scaladotfiles.files.ManagedFilesPlugin
import sbt.*
import scalafix.sbt.ScalafixPlugin

import Keys.*

/** An "sbt-github-actions–like" way to configure Scalafix: declare rules and per-rule settings as
  * sbt keys, and have the build generate a `.scalafix.conf` from them. A separate file is generated
  * per configuration (`Compile`/`Test`), so e.g. `Test` can run a more relaxed rule set than
  * `Compile`.
  *
  * Auto-applied wherever sbt-scalafix is. The configuration is build-wide: declare the keys at
  * `ThisBuild` (e.g. `ThisBuild / Compile / scalafixConfiguredRules`), and every project reads the
  * same generated files at the build root. The generated file is checked in and wired into
  * sbt-scalafix's `scalafixConfig`, so the IDE and the Scalafix CLI pick it up too.
  */
object ScalafixConfigPlugin extends AutoPlugin {

  override def trigger: PluginTrigger = allRequirements
  override def requires: Plugins = ScalafixPlugin && ManagedFilesPlugin

  import ScalafixPlugin.autoImport.scalafixConfig

  object autoImport {

    val scalafixConfiguredRules = settingKey[Seq[String]](
      "Scalafix rules to run, rendered as the `rules = [...]` array in the generated config. " +
        "Build-wide: set at `ThisBuild` (project-level values are not read)."
    )

    val scalafixConfiguredSettings = settingKey[Map[String, Any]](
      "Per-rule Scalafix settings, rendered as HOCON blocks. Values may be String, Boolean, " +
        "numbers, null, Seq[Any] (lists) or nested Map[String, Any] (objects). Build-wide: set " +
        "at `ThisBuild`."
    )

    val scalafixConfiguredHeader = settingKey[String](
      "Header prepended to the generated .scalafix.conf, verbatim (write HOCON `#` comments). " +
        "Defaults to a \"generated, do not edit\" banner; set to \"\" to omit. Set it at " +
        "`ThisBuild` for every configuration, or per configuration (e.g. " +
        "`ThisBuild / Test / scalafixConfiguredHeader`)."
    )

    /** The default "generated, do not edit" banner, but naming `pluginName` as the plugin that
      * produced the file. E.g.
      * `ThisBuild / scalafixConfiguredHeader := scalafixConfiguredDefaultHeaderFor("sbt-my-company")`.
      */
    def scalafixConfiguredDefaultHeaderFor(pluginName: String): String = ScalafixConfig
      .defaultHeaderFor(pluginName)

    val scalafixConfiguredFile = settingKey[File](
      "Path of the generated .scalafix.conf for this configuration (checked in)"
    )

    // @transient: side-effecting (reads/writes files on disk), so sbt 2 must not cache it.
    @transient
    val scalafixConfiguredGenerate = taskKey[File](
      "Generate the .scalafix.conf for this configuration from the scalafixConfigured* keys"
    )

    // @transient: side-effecting (reads/writes files on disk), so sbt 2 must not cache it.
    @transient
    val scalafixConfiguredCheck = taskKey[Unit](
      "Fail if the generated .scalafix.conf is out of date with the scalafixConfigured* keys"
    )

    // @transient: side-effecting (reads/writes files on disk), so sbt 2 must not cache it.
    @transient
    val scalafixConfiguredGenerateAll = taskKey[Unit](
      "Generate .scalafix.conf for all configurations (Compile + Test)"
    )

    // @transient: side-effecting (reads/writes files on disk), so sbt 2 must not cache it.
    @transient
    val scalafixConfiguredCheckAll = taskKey[Unit](
      "Check .scalafix.conf for all configurations (Compile + Test)"
    )

  }

  import autoImport.*

  // Everything except the `scalafixConfig` wiring lives at build level: there is one config file
  // per configuration for the whole build, so one set of keys and tasks produces it.
  private def configScopedBuildSettings(config: Configuration): Seq[Setting[?]] =
    inConfig(config)(
      Seq(
        scalafixConfiguredFile := {
          // `.scalafix.conf` for Compile so editors/CLI find it by default; a sibling file
          // for every other configuration.
          val name =
            if (config == Compile)
              ".scalafix.conf"
            else
              s".scalafix.${config.name}.conf"
          (ThisBuild / baseDirectory).value / name
        },
        scalafixConfiguredGenerate := {
          val file = scalafixConfiguredFile.value
          val contents = ScalafixConfig.render(
            ScalafixConfig(
              rules = scalafixConfiguredRules.value,
              settings = scalafixConfiguredSettings.value,
            ),
            scalafixConfiguredHeader.value,
          )
          FileManager.generate(Map(file -> contents), IO.write(_, _))
          streams.value.log.info(s"[scalafixConfiguredGenerate] (${config.name}) wrote $file")
          file
        },
        scalafixConfiguredCheck := {
          val log = streams.value.log
          val file = scalafixConfiguredFile.value
          val expected = ScalafixConfig.render(
            ScalafixConfig(
              rules = scalafixConfiguredRules.value,
              settings = scalafixConfiguredSettings.value,
            ),
            scalafixConfiguredHeader.value,
          )
          if (FileManager.check(Map(file -> expected), IO.read(_), _.isFile).nonEmpty)
            sys.error(
              s"[scalafixConfiguredCheck] (${config.name}) $file is out of date — " +
                s"run scalafixConfiguredGenerate"
            )
          else
            log.info(s"[scalafixConfiguredCheck] (${config.name}) $file is up to date")
        },
      )
    )

  // Auto-wire sbt-scalafix to the generated file when this configuration declares rules. This is
  // sbt-scalafix's key, read per project, so every project gets the same build-level value.
  private def configScopedProjectSettings(config: Configuration): Seq[Setting[?]] =
    inConfig(config)(
      Seq(
        scalafixConfig := {
          if ((ThisBuild / config / scalafixConfiguredRules).value.nonEmpty)
            Some((ThisBuild / config / scalafixConfiguredFile).value)
          else
            scalafixConfig.value
        }
      )
    )

  // Global fallbacks, so values set at `ThisBuild` win regardless of plugin ordering. Note that
  // `Test` delegates to `Compile` before reaching these, so a configuration with no rules of its
  // own inherits `Compile`'s.
  override def globalSettings: Seq[Setting[?]] =
    Seq(
      scalafixConfiguredRules := Seq.empty,
      scalafixConfiguredSettings := Map.empty,
      scalafixConfiguredHeader := ScalafixConfig.defaultHeader,
    )

  override def buildSettings: Seq[Setting[?]] =
    configScopedBuildSettings(Compile) ++
      configScopedBuildSettings(Test) ++
      Seq(
        scalafixConfiguredGenerateAll := Def
          .sequential(
            Compile / scalafixConfiguredGenerate,
            Test / scalafixConfiguredGenerate,
          )
          .value,
        scalafixConfiguredCheckAll := Def
          .sequential(
            Compile / scalafixConfiguredCheck,
            Test / scalafixConfiguredCheck,
          )
          .value,
      )

  override def projectSettings: Seq[Setting[?]] =
    configScopedProjectSettings(Compile) ++ configScopedProjectSettings(Test)

}
