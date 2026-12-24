/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

import com.github.jengelman.gradle.plugins.shadow.transformers.ApacheLicenseResourceTransformer
import com.github.jengelman.gradle.plugins.shadow.transformers.ApacheNoticeResourceTransformer
import java.security.MessageDigest

plugins {
  id("tds-java-base-conventions")
  alias(tdsLibs.plugins.shadow)
  alias(tdsLibs.plugins.cyclonedx.bom)
  alias(tdsLibs.plugins.spotless)
  application
}

extra["project.title"] = "TDS Monitor"

description = "A Swing application for downloading and analyzing THREDDS Data Server logs."

val mainClassName = "thredds.ui.monitor.TdsMonitor"

val downloadsDir = rootProject.layout.buildDirectory.dir("downloads").get()

dependencies {
  implementation(platform(project(":tds-platform")))

  implementation(tdsLibs.guava)
  implementation(tdsLibs.httpcomponents.httpclient)
  implementation(tdsLibs.jfree.jcommon)
  implementation(tdsLibs.jfree.jfreechart)
  implementation(tdsLibs.lgooddatepicker)
  implementation(tdsLibs.re2j)
  implementation(tdsLibs.ucar.cdmCore)
  implementation(tdsLibs.ucar.httpservices)
  implementation(tdsLibs.ucar.uibase)

  runtimeOnly(tdsLibs.log4j.slf4j2Impl)

  testImplementation(platform(project(":tds-testing-platform")))

  testImplementation(tdsLibs.google.truth)
  testImplementation(tdsLibs.junit.jupiterApi)

  testRuntimeOnly(tdsLibs.junit.platformLauncher)
  testRuntimeOnly(tdsLibs.junit.jupiterEngine)
}

application { mainClass = mainClassName }

tasks.jar { manifest { attributes["Main-Class"] = mainClassName } }

tasks.shadowJar {
  archiveBaseName = "tdsMonitor"
  archiveClassifier = ""
  destinationDirectory = downloadsDir
  duplicatesStrategy = DuplicatesStrategy.INCLUDE
  transform(ApacheLicenseResourceTransformer::class.java)
  transform(ApacheNoticeResourceTransformer::class.java)
  mergeServiceFiles()
  filesMatching("log4j2.xml") { duplicatesStrategy = DuplicatesStrategy.FAIL }
  from(rootDir.absolutePath) {
    include("LICENSE")
    into("META-INF/unidata-license")
  }
  manifest {
    attributes["Main-Class"] = mainClassName
    attributes["Implementation-Title"] = project.extra["project.title"]
    attributes["Implementation-Version"] = "${project.version}"
    attributes["Implementation-Vendor"] = project.extra["project.vendor"]
    attributes["Implementation-URL"] = project.extra["project.url"]
  }
}

tasks.cyclonedxDirectBom {
  xmlOutput = downloadsDir.file("tdsMonitor-${project.version}-sbom.xml").asFile
  jsonOutput = downloadsDir.file("tdsMonitor-${project.version}-sbom.json").asFile
  dependsOn(tasks.testClasses, tasks.shadowJar)
}

// TODO: move this, and the copies in tds and tdm, into a shared convention plugin
val createChecksums =
  tasks.register("createChecksums") {
    group = "build"
    description = "Create .sha1, .sha256, and .md5 checksum files for the uber-jar and SBOMs."

    doLast {
      listOf("MD5", "SHA-1", "SHA-256").forEach { algorithm ->
        fileTree(downloadsDir) {
            include("tdsMonitor-*.jar", "tdsMonitor-*.json", "tdsMonitor-*.xml")
          }
          .forEach { jarFile ->
            MessageDigest.getInstance(algorithm)
              .let { md ->
                md.digest(file(jarFile).readBytes()).let {
                  BigInteger(1, it).toString(16).padStart(md.digestLength * 2, '0')
                }
              }
              .let { checksum ->
                downloadsDir
                  .file("${jarFile.name}.${algorithm.lowercase().replace("-", "")}")
                  .asFile
                  .writeText(checksum)
              }
          }
      }
    }
    dependsOn(tasks.cyclonedxBom, tasks.shadowJar)
  }

tasks.assemble { dependsOn(tasks.cyclonedxBom, createChecksums) }

spotless {
  java {
    target("src/*/java/**/*.java")
    eclipse().configFile("$rootDir/project-files/code-styles/eclipse-style-guide.xml")
    encoding("UTF-8")
  }
}
