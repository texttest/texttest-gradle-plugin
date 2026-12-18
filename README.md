# TextTest Gradle plugin

Runs [TextTest](https://texttest.org) approval tests from Gradle, in the console, in a way that
suits people, coding agents and CI alike:

- **It never waits for a person.** TextTest runs with `-con` and an empty stdin, which answers
  "continue" to the "Approve?" question for each failed test. Nothing is ever approved: that
  stays a person's job, in the TextTest GUI.
- **A run that tested nothing fails.** A failed test fails the task, and so does a selection
  that matches no test, which TextTest reports as "Rejected Application" with exit code 0.
- **Every sandbox is kept**, passed or failed (`-keeptmp`), in `build/texttest-tmp/<run>/`, so a
  failure can be read after the run instead of running it again. `gradlew clean` removes them.
- **Tests that run `java` get the project's JDK**: its `bin` folder goes first on the tests'
  PATH.
- It works with Gradle's configuration cache.

Tried with Gradle 9.9 and Java 17 or newer. It needs `texttestc` on the PATH.

## Using it

In `build.gradle`:

```groovy
plugins {
  id 'org.texttest' version '0.1.0'
}
```

To use a version built from source instead, put this repository next to your project, include
it in your project's `settings.gradle`, and leave out the `version`:

```groovy
pluginManagement {
  includeBuild('../texttest-gradle-plugin')
}
```

That adds a `texttest` task, which runs every suite in `src/test/texttest`:

```
./gradlew texttest
./gradlew texttest -PtexttestArgs="-a mysuite -t ^my_test$"
```

`-PtexttestArgs` adds TextTest options to the command line; quote an option that has spaces in
it.

### Settings

Every setting has a default, so the `texttest { }` block is only needed to change one:

```groovy
texttest {
  executable = 'texttestc'                               // the console runner
  testDirectory = file('src/test/texttest')              // passed as -d
  sandboxDirectory = layout.buildDirectory.dir('texttest-tmp')  // TEXTTEST_TMP
  keepSandboxes = true                                   // -keeptmp
  javaHome = ...  // put first on the PATH; default: the Java toolchain, in a Java project
  extraArgs = []  // default: -PtexttestArgs
}
```

### More runs

Each run is a task of type `org.texttest.gradle.TextTestRun`. It takes the block's settings
unless it sets its own, and adds `applications` (`-a`), `versions` (`-v`) and `environment`:

```groovy
// Build what the tests run first
tasks.withType(org.texttest.gradle.TextTestRun).configureEach {
  dependsOn 'bootJar'
}

// The 'gui' suite again, as version 'mariadb'
tasks.register('texttestMariadb', org.texttest.gradle.TextTestRun) {
  applications = ['gui']
  versions = ['mariadb']
  mustRunAfter 'texttest'
}
```

### Running a Java program under test

A TextTest configuration can't easily know where Gradle keeps a project's classes and
dependencies. The `JavaArgsFile` task writes them as a Java argument file:

```groovy
tasks.register('testRig', org.texttest.gradle.JavaArgsFile) {
  classpath.from(sourceSets.test.runtimeClasspath)
  argsFile = layout.buildDirectory.file('test-rig.args')
}
tasks.withType(org.texttest.gradle.TextTestRun).configureEach { dependsOn 'testRig' }
```

and the configuration runs the program with it:

```
executable:com.example.MyTestRig
interpreter:java @${TEXTTEST_ROOT}/../../../../build/test-rig.args
```

(`TEXTTEST_ROOT` is the suite's folder, here `src/test/texttest/<suite>`.)

## Approving results

This plugin only runs tests. To view the differences and approve them, build what the tests
need, then open the TextTest GUI: `texttest -d src/test/texttest`.

## Building

```
./gradlew build
```

### Publishing

To the [Gradle Plugin Portal](https://plugins.gradle.org), with the API key in
`~/.gradle/gradle.properties` (`gradle.publish.key` and `gradle.publish.secret`):

```
./gradlew publishPlugins --validate-only   # checks, uploads nothing
./gradlew publishPlugins
```

The version must not end in `-SNAPSHOT`.

`validatePlugins` (part of `build`) checks the task types' annotations.
