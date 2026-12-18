package org.texttest.gradle;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.BuildTask;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The {@link JavaArgsFile} task, run by Gradle TestKit. */
class JavaArgsFileTest {

	@TempDir
	Path tempDir;

	TestProject project;

	@BeforeEach
	void setUp() {
		this.project = new TestProject(this.tempDir);
	}

	private String argsFile() throws IOException {
		return Files.readString(this.project.file("build/test-rig.args"), StandardCharsets.UTF_8);
	}

	private String slashed(String relative) {
		return this.project.file(relative).toString().replace('\\', '/');
	}

	@Test
	void writesTheClasspathWithForwardSlashesAndThisComputersSeparator() throws IOException {
		project.write("libs/a/A.class", "").write("libs/b/B.class", "");
		project.write("build.gradle", """
				plugins { id 'org.texttest' }
				tasks.register('testRig', org.texttest.gradle.JavaArgsFile) {
				  classpath.from('libs/a', 'libs/b')
				  argsFile = layout.buildDirectory.file('test-rig.args')
				}
				""");

		project.build("testRig");

		assertThat(argsFile()).isEqualTo("-cp \"" + slashed("libs/a") + File.pathSeparator + slashed("libs/b") + "\"\n")
			.doesNotContain("\\");
	}

	@Test
	void isUpToDateTheSecondTime() {
		project.write("libs/a/A.class", "");
		project.write("build.gradle", """
				plugins { id 'org.texttest' }
				tasks.register('testRig', org.texttest.gradle.JavaArgsFile) {
				  classpath.from('libs/a')
				  argsFile = layout.buildDirectory.file('test-rig.args')
				}
				""");

		assertThat(project.build("testRig").task(":testRig").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
		assertThat(project.build("testRig").task(":testRig").getOutcome()).isEqualTo(TaskOutcome.UP_TO_DATE);
	}

	@Test
	void buildsTheTestRuntimeClasspathFirst() throws IOException {
		project.write("src/main/java/demo/Owner.java", "package demo; public class Owner {}\n");
		project.write("src/main/resources/app.properties", "x=1\n");
		project.write("src/test/java/demo/TestRig.java", "package demo; public class TestRig { Owner owner; }\n");
		project.write("build.gradle", """
				plugins {
				  id 'java'
				  id 'org.texttest'
				}
				tasks.register('testRig', org.texttest.gradle.JavaArgsFile) {
				  classpath.from(sourceSets.test.runtimeClasspath)
				  argsFile = layout.buildDirectory.file('test-rig.args')
				}
				""");

		BuildResult result = project.build("testRig");

		assertThat(result.getTasks()).extracting(BuildTask::getPath)
			.containsSubsequence(":compileJava", ":testRig")
			.containsSubsequence(":processResources", ":testRig")
			.containsSubsequence(":compileTestJava", ":testRig");
		assertThat(result.task(":compileTestJava").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
		assertThat(argsFile()).contains(slashed("build/classes/java/main"), slashed("build/classes/java/test"),
				slashed("build/resources/main"));
	}

}
