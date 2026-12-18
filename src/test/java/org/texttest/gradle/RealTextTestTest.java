package org.texttest.gradle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.gradle.testkit.runner.BuildResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * End to end, with the real {@code texttestc} from the PATH: skipped when it isn't installed.
 * The suite's program is a one-file Java program, run with {@code interpreter:java}, so it runs
 * on any system and gets its Java from the PATH the plugin sets up.
 */
@Timeout(value = 5, unit = java.util.concurrent.TimeUnit.MINUTES, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class RealTextTestTest {

	@TempDir
	Path tempDir;

	TestProject project;

	@BeforeEach
	void setUp() {
		assumeTrue(onPath("texttestc"), "texttestc is not on the PATH");
		this.project = new TestProject(this.tempDir);
		this.project.write("build.gradle", """
				plugins {
				  id 'java'
				  id 'org.texttest'
				}
				""");
		this.project.write("src/test/texttest/hello/Hello.java", """
				public class Hello {
				  public static void main(String[] args) {
				    System.out.println("Hello, TextTest");
				  }
				}
				""");
		this.project.write("src/test/texttest/hello/config.hello",
				"executable:${TEXTTEST_ROOT}/Hello.java\ninterpreter:java\n");
		this.project.write("src/test/texttest/hello/testsuite.hello", "greet\n");
		// TextTest compares with the line endings the program printed.
		approve("Hello, TextTest");
		this.project.write("src/test/texttest/hello/greet/errors.hello", "");
	}

	private void approve(String output) {
		this.project.write("src/test/texttest/hello/greet/output.hello", output + System.lineSeparator());
	}

	private static boolean onPath(String program) {
		String path = System.getenv("PATH");
		if (path == null) {
			return false;
		}
		String[] names = FakeTextTest.isWindows() ? new String[] { program + ".exe", program + ".cmd", program + ".bat" }
				: new String[] { program };
		return Stream.of(path.split(File.pathSeparator))
			.filter(folder -> !folder.isEmpty())
			.flatMap(folder -> Stream.of(names).map(name -> Path.of(folder, name)))
			.anyMatch(Files::isRegularFile);
	}

	@Test
	void aMatchingResultPasses() {
		BuildResult result = project.build("texttest");

		assertThat(result.getOutput()).contains("HELLO test-case greet succeeded");
		assertThat(project.file("build/texttest-tmp")).isDirectory();
	}

	@Test
	void aChangedResultFailsWithoutApprovingIt() throws Exception {
		approve("Goodbye, TextTest");

		BuildResult result = project.buildAndFail("texttest");

		assertThat(result.getOutput()).contains("HELLO test-case greet FAILED")
			.contains("TextTest reported failures (exit code")
			.contains("The tests' sandboxes are kept in " + project.file("build/texttest-tmp"));
		assertThat(project.file("src/test/texttest/hello/greet/output.hello")).content()
			.isEqualTo("Goodbye, TextTest" + System.lineSeparator());
	}

	@Test
	void aSelectionThatMatchesNoTestFails() {
		BuildResult result = project.buildAndFail("texttest", "-PtexttestArgs=-t ^nothing$");

		assertThat(result.getOutput()).contains("Rejected Application HELLO")
			.contains("TextTest rejected a suite: no tests ran.");
	}

	@Test
	void aSelectionThatMatchesTestsInOnlyOneSuitePasses() {
		project.write("src/test/texttest/other/Hello.java", """
				public class Hello {
				  public static void main(String[] args) {
				    System.out.println("Hello, TextTest");
				  }
				}
				""");
		project.write("src/test/texttest/other/config.other", "executable:${TEXTTEST_ROOT}/Hello.java\ninterpreter:java\n");
		project.write("src/test/texttest/other/testsuite.other", "solo\n");
		project.write("src/test/texttest/other/solo/output.other", "Hello, TextTest" + System.lineSeparator());
		project.write("src/test/texttest/other/solo/errors.other", "");

		BuildResult result = project.build("texttest", "-PtexttestArgs=-t ^greet$");

		assertThat(result.getOutput()).contains("Rejected Application OTHER").contains("HELLO test-case greet succeeded");
	}

}
