package org.texttest.gradle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.texttest.gradle.TestProject.groovy;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.texttest.gradle.FakeTextTest.Record;

/**
 * The {@code texttest} task and other {@link TextTestRun} tasks, run by Gradle TestKit with a
 * fake {@code texttestc} ({@link FakeTextTest}) that records how it was started.
 */
class TextTestRunTest {

	private static final String KEPT = "The tests' sandboxes are kept in ";

	@TempDir
	Path tempDir;

	TestProject project;

	Path record;

	Path fake;

	@BeforeEach
	void setUp() throws IOException {
		this.project = new TestProject(this.tempDir.resolve("project"));
		Path tools = Files.createDirectories(this.tempDir.resolve("tools"));
		this.record = tools.resolve("record.txt");
		this.fake = FakeTextTest.install(tools, this.record);
	}

	/** A build script applying the plugin, with the fake runner, then {@code more}. */
	private void buildScript(String plugins, String more) {
		this.project.write("build.gradle", "plugins {\n" + plugins + "\n}\n\ntexttest {\n  executable = " + groovy(this.fake)
				+ "\n}\n\n" + more);
	}

	private void buildScript(String more) {
		buildScript("  id 'org.texttest'", more);
	}

	private Record lastRun() {
		return Record.read(this.record);
	}

	private String path(String relative) {
		return this.project.file(relative).toString();
	}

	@Nested
	class CommandLine {

		@Test
		void byDefaultRunsEverySuiteInTheConsoleKeepingSandboxes() {
			buildScript("");

			BuildResult result = project.build("texttest");

			assertThat(result.task(":texttest").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
			Record run = lastRun();
			assertThat(run.args()).containsExactly("-d", path("src/test/texttest"), "-con", "-keeptmp");
			assertThat(Path.of(run.args().get(1))).isAbsolute();
			assertThat(run.workingDirectory()).isEqualTo(project.dir.toString());
			assertThat(result.getOutput()).contains(KEPT + path("build/texttest-tmp"));
		}

		@Test
		void withoutKeepingSandboxesThereIsNoKeeptmpAndNoMessage() {
			buildScript("texttest { keepSandboxes = false }\n");

			BuildResult result = project.build("texttest");

			assertThat(lastRun().args()).containsExactly("-d", path("src/test/texttest"), "-con");
			assertThat(result.getOutput()).doesNotContain(KEPT);
		}

		@Test
		void joinsApplicationsAndVersionsWithCommas() {
			buildScript("""
					tasks.register('texttestMariadb', org.texttest.gradle.TextTestRun) {
					  applications = ['gui', 'api']
					  versions = ['mariadb', 'slow']
					}
					""");

			project.build("texttestMariadb");

			assertThat(lastRun().args()).containsExactly("-d", path("src/test/texttest"), "-con", "-keeptmp", "-a", "gui,api",
					"-v", "mariadb,slow");
		}

		@Test
		void oneApplicationAndVersionAreGivenAsTheyAre() {
			buildScript("""
					tasks.register('texttestGui', org.texttest.gradle.TextTestRun) {
					  applications = ['gui']
					  versions = ['mariadb']
					}
					""");

			project.build("texttestGui");

			assertThat(lastRun().args()).endsWith("-a", "gui", "-v", "mariadb");
		}

		@Test
		void texttestArgsComeLastSplitLikeACommandLine() {
			buildScript("""
					tasks.register('texttestGui', org.texttest.gradle.TextTestRun) {
					  applications = ['gui']
					}
					""");

			project.build("texttestGui", "-PtexttestArgs=-t \"add owner\" -c 'my checkout'");

			assertThat(lastRun().args()).containsExactly("-d", path("src/test/texttest"), "-con", "-keeptmp", "-a", "gui", "-t",
					"add owner", "-c", "my checkout");
		}

		@Test
		void withoutTexttestArgsThereAreNoExtraArgs() {
			// A regression test: extraArgs had no value at all when -PtexttestArgs wasn't given.
			buildScript("""
					tasks.register('printExtraArgs') {
					  def extra = texttest.extraArgs
					  doLast { println "extraArgs=${extra.get()}" }
					}
					""");

			BuildResult result = project.build("printExtraArgs", "texttest");

			assertThat(result.getOutput()).contains("extraArgs=[]");
			assertThat(lastRun().args()).containsExactly("-d", path("src/test/texttest"), "-con", "-keeptmp");
		}

	}

	@Nested
	class Settings {

		private static final String EXTENSION = """
				texttest {
				  testDirectory = file('suites')
				  sandboxDirectory = layout.buildDirectory.dir('shared-tmp')
				  keepSandboxes = false
				  extraArgs = ['-shared']
				}
				""";

		@Test
		void tasksTakeTheExtensionsSettings() {
			buildScript(EXTENSION + """
					tasks.register('texttestOther', org.texttest.gradle.TextTestRun)
					""");

			project.build("texttestOther");

			Record run = lastRun();
			assertThat(run.args()).containsExactly("-d", path("suites"), "-con", "-shared");
			assertThat(run.texttestTmp()).isEqualTo(path("build/shared-tmp"));
		}

		@Test
		void aTaskCanOverrideEachSetting() throws IOException {
			Path otherFake = FakeTextTest.install(Files.createDirectories(tempDir.resolve("other-tools")), record);
			buildScript(EXTENSION + """
					tasks.register('texttestOther', org.texttest.gradle.TextTestRun) {
					  executable = %s
					  testDirectory = file('other-suites')
					  sandboxDirectory = layout.buildDirectory.dir('other-tmp')
					  keepSandboxes = true
					  extraArgs = ['-own']
					}
					""".formatted(groovy(otherFake)));
			Files.delete(fake); // so only the task's own executable can have run

			BuildResult result = project.build("texttestOther");

			Record run = lastRun();
			assertThat(run.args()).containsExactly("-d", path("other-suites"), "-con", "-keeptmp", "-own");
			assertThat(run.texttestTmp()).isEqualTo(path("build/other-tmp"));
			assertThat(result.getOutput()).contains(KEPT + path("build/other-tmp"));
		}

		@Test
		void texttestArgsDoNotReplaceExtraArgsSetInTheBuild() {
			buildScript(EXTENSION);

			project.build("texttest", "-PtexttestArgs=-t ignored");

			assertThat(lastRun().args()).containsExactly("-d", path("suites"), "-con", "-shared");
		}

	}

	@Nested
	class Environment {

		@Test
		void sandboxesGoInBuildTexttestTmp() {
			buildScript("");

			project.build("texttest");

			assertThat(lastRun().texttestTmp()).isEqualTo(path("build/texttest-tmp"));
		}

		@Test
		void environmentValuesReachTheProcess() {
			buildScript("""
					tasks.named('texttest') {
					  environment = [FAKE_TEST_DB: 'mariadb', FAKE_TEST_SPACED: 'a b']
					}
					""");

			project.build("texttest");

			assertThat(lastRun().environment()).containsExactlyInAnyOrderEntriesOf(
					Map.of("FAKE_TEST_DB", "mariadb", "FAKE_TEST_SPACED", "a b"));
		}

		@Test
		@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
		void stdinIsEmptySoTheRunNeverWaitsForAnAnswer() {
			buildScript("");

			project.build("texttest");

			assertThat(lastRun().stdinBytes()).isZero();
		}

	}

	/** javaHome/bin goes first on the PATH; the build gets a PATH that starts with a marker. */
	@Nested
	class JavaOnThePath {

		private Path marker;

		@BeforeEach
		void markThePath() {
			this.marker = tempDir.resolve("marker-bin");
			Map<String, String> environment = new HashMap<>(System.getenv());
			String name = environment.keySet().stream().filter(key -> key.equalsIgnoreCase("PATH")).findFirst().orElse("PATH");
			environment.put(name, this.marker + File.pathSeparator + environment.getOrDefault(name, ""));
			project.environment(environment);
		}

		@Test
		void javaHomeSetInTheBuildGoesFirst() {
			buildScript("texttest { javaHome = file('my-jdk') }\n");

			project.build("texttest");

			Record run = lastRun();
			assertThat(run.path()).as("javaHome/bin, then the PATH as it was").startsWith(path("my-jdk/bin"), marker.toString());
			assertThat(run.pathVariables()).as("variables named PATH in any case").isEqualTo(1);
		}

		@ParameterizedTest(name = "java plugin {0} org.texttest")
		@ValueSource(strings = { "before", "after" })
		void inAJavaProjectTheToolchainGoesFirst(String order) throws IOException {
			String plugins = order.equals("before") ? "  id 'java'\n  id 'org.texttest'" : "  id 'org.texttest'\n  id 'java'";
			buildScript(plugins, "println \"GRADLE_JAVA_HOME=${System.getProperty('java.home')}\"\n");

			BuildResult result = project.build("texttest");

			// No toolchain is set, so it's the JVM running Gradle.
			String javaHome = result.getOutput().lines().filter(line -> line.startsWith("GRADLE_JAVA_HOME=")).findFirst()
				.orElseThrow().substring("GRADLE_JAVA_HOME=".length());
			Record run = lastRun();
			assertThat(Files.isSameFile(Path.of(run.pathFirst()), Path.of(javaHome, "bin"))).as(run.pathFirst()).isTrue();
			assertThat(run.path().get(1)).as("then the PATH as it was").isEqualTo(this.marker.toString());
			assertThat(run.pathVariables()).as("variables named PATH in any case").isEqualTo(1);
		}

		@Test
		void withoutTheJavaPluginThePathIsLeftAlone() {
			buildScript("");

			project.build("texttest");

			Record run = lastRun();
			assertThat(run.pathFirst()).isEqualTo(this.marker.toString());
			assertThat(run.pathVariables()).isEqualTo(1);
		}

	}

	@Nested
	class Failures {

		@Test
		void aNonZeroExitFailsTheBuildAndSaysWhereTheSandboxesAre() {
			buildScript("""
					tasks.named('texttest') {
					  environment = [FAKE_EXIT: '3', FAKE_STDOUT: 'differences in output', FAKE_STDERR: 'a warning']
					}
					""");

			BuildResult result = project.buildAndFail("texttest");

			assertThat(result.task(":texttest").getOutcome()).isEqualTo(TaskOutcome.FAILED);
			assertThat(result.getOutput()).contains("TextTest reported failures (exit code 3)")
				.contains("and the sandboxes in " + path("build/texttest-tmp"))
				.contains(KEPT + path("build/texttest-tmp"))
				.as("what TextTest printed is on the console").contains("differences in output", "a warning");
		}

		@Test
		void aNonZeroExitWithoutKeptSandboxesDoesNotMentionThem() {
			buildScript("""
					texttest { keepSandboxes = false }
					tasks.named('texttest') { environment = [FAKE_EXIT: '1'] }
					""");

			BuildResult result = project.buildAndFail("texttest");

			assertThat(result.getOutput()).contains("TextTest reported failures (exit code 1). See the differences above.")
				.doesNotContain("sandboxes");
		}

		@ParameterizedTest(name = "on {0}")
		@ValueSource(strings = { "FAKE_STDOUT", "FAKE_STDERR" })
		void aRejectedApplicationFailsTheBuildEvenWithExitCodeZero(String stream) {
			buildScript("""
					tasks.named('texttest') {
					  environment = [FAKE_EXIT: '0', %s: 'Rejected Application GUI - no tests matching the selection criteria found.']
					}
					""".formatted(stream));

			BuildResult result = project.buildAndFail("texttest");

			assertThat(result.task(":texttest").getOutcome()).isEqualTo(TaskOutcome.FAILED);
			assertThat(result.getOutput()).contains("TextTest rejected a suite: no tests ran.")
				.contains(KEPT + path("build/texttest-tmp"));
		}

		@Test
		void aRejectedApplicationIsFineWhenAnotherRanItsTests() {
			buildScript("""
					tasks.named('texttest') {
					  environment = [FAKE_EXIT: '0', FAKE_STDOUT: '''\
					Using local queues for Application GUI
					Using local queues for Application API
					Q: Submitting GUI test-case add_owner to default local queue
					Rejected Application API - no tests matching the selection criteria found.
					S: GUI test-case add_owner succeeded on host''']
					}
					""");

			BuildResult result = project.build("texttest", "-PtexttestArgs=-t ^add_owner$");

			assertThat(result.task(":texttest").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
			assertThat(result.getOutput()).contains("Rejected Application API");
		}

		@Test
		void aRunnerThatCannotStartStillSaysWhereTheSandboxesAre() throws IOException {
			buildScript("");
			Files.delete(fake);

			BuildResult result = project.buildAndFail("texttest");

			assertThat(result.getOutput()).contains(KEPT + path("build/texttest-tmp"));
		}

	}

	@Nested
	class GradleBehaviour {

		@Test
		void runsEveryTimeNeverUpToDate() throws IOException {
			buildScript("");

			project.build("texttest");
			Files.delete(record);
			BuildResult second = project.build("texttest");

			assertThat(second.task(":texttest").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
			assertThat(record).exists();
		}

		@ParameterizedTest(name = "with plugins {0}")
		@ValueSource(strings = { "org.texttest", "java, org.texttest" })
		void worksWithTheConfigurationCache(String plugins) throws IOException {
			buildScript(String.join("\n", List.of(plugins.split(", ")).stream().map(id -> "  id '" + id + "'").toList()), """
					tasks.register('texttestGui', org.texttest.gradle.TextTestRun) {
					  applications = ['gui']
					  environment = [FAKE_TEST_DB: 'mariadb']
					}
					""");

			BuildResult first = project.build("texttestGui", "--configuration-cache", "-PtexttestArgs=-t 'add owner'");
			assertThat(first.getOutput()).contains("Configuration cache entry stored.").doesNotContainIgnoringCase("problem");

			Files.delete(record);
			BuildResult second = project.build("texttestGui", "--configuration-cache", "-PtexttestArgs=-t 'add owner'");
			assertThat(second.getOutput()).contains("Configuration cache entry reused.");
			assertThat(second.task(":texttestGui").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
			Record run = lastRun();
			assertThat(run.args()).endsWith("-a", "gui", "-t", "add owner");
			assertThat(run.environment()).containsEntry("FAKE_TEST_DB", "mariadb");
		}

	}

}
