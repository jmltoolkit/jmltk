<!--
    Note that edits to this readme should be done via `docs/readme.md`.
    Modifying this file directly within the root directory risks it being overwritten. 
-->

# KeY-JavaParser

![Logo](doc/logo.png)

[![Maven Central](https://img.shields.io/maven-central/v/io.github.jmltoolkit/jmlparser-core.svg)](http://search.maven.org/#search%7Cgav%7C1%7Cg%3A%22io.github.jmltoolkit)
[![Tests](https://github.com/jmltoolkit/jmltk/actions/workflows/gradle_tests.yml/badge.svg)](https://github.com/jmltoolkit/jmltk/actions/workflows/gradle_tests.yml)
[![Coverage Status](https://codecov.io/gh/javaparser/javaparser/branch/master/graphs/badge.svg?branch=master)](https://app.codecov.io/gh/javaparser/javaparser?branch=master)
[![License LGPL-3/Apache-2.0](https://img.shields.io/badge/license-LGPL--3%2FApache--2.0-blue.svg)](LICENSE)

This project contains a set of libraries implementing parser and tools for the Java Modeling Language with support for
Java 25.

[Documentation is available](https://jmltoolkit.github.io/)

## Setup

**Gradle**:
```kotlin
implementation("com.github.javaparser:javaparser-symbol-solver-core:$$mvnversion$$")
```

**Maven**:
```xml

<dependency>
    <groupId>io.github.jmltoolkit</groupId>
    <artifactId>jmlparser-core</artifactId>
    <version>$$mvnversion$$</version>
</dependency>
```

## Command-line tool and updater

The Gradle distribution in `tools/cli` ships the `jmltk` launcher (`bin/jmltk`), the language-server
launcher (`bin/jmltk-lsp`), and an in-place updater (`bin/updater.py`). Run the CLI with
`bin/jmltk --help`; the distribution includes all jars under `lib/`.

To update an installed distribution from GitHub Releases, run:

```bash
bin/updater.py --target /path/to/jmltk
```

The updater downloads the release distribution ZIP (an asset containing `bin/jmltk` and `lib/`),
replaces the managed `bin/` and `lib/` directories as a staged swap (removing stale versioned jars),
and records the release date in `.jmltk-release-date`. Pre-releases are included by default
(`--no-pre-releases` restricts updates to stable releases; `--force` reinstalls the latest release).
The optional `GITHUB_TOKEN` environment variable raises the GitHub API rate limit.

## License

JavaParser is available either under the terms of the LGPL License or the Apache License. You as the user are entitled
to choose the terms under which adopt JavaParser.

For details about the LGPL License please refer
to [LICENSE.LGPL](ttps://github.com/javaparser/javaparser/blob/master/LICENSE.LGPL).

For details about the Apache License please refer
to [LICENSE.APACHE](ttps://github.com/javaparser/javaparser/blob/master/LICENSE.APACHE).
