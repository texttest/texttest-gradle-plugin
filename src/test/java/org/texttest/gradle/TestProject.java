package org.texttest.gradle;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;

/** A Gradle project in a temporary folder, built with this plugin by Gradle TestKit. */
final class TestProject {

	final Path dir;

	private Map<String, String> environment;

	TestProject(Path tempDir) {
		try {
			// The real path: Windows may give the temp folder a short (8.3) name.
			this.dir = Files.createDirectories(tempDir).toRealPath();
			write("settings.gradle", "rootProject.name = 'sample'\n");
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	TestProject write(String path, String content) {
		try {
			Path file = this.dir.resolve(path);
			Files.createDirectories(file.getParent());
			Files.writeString(file, content, StandardCharsets.UTF_8);
			return this;
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/** Runs the build with this environment instead of the test's own. */
	TestProject environment(Map<String, String> environment) {
		this.environment = new HashMap<>(environment);
		return this;
	}

	Path file(String path) {
		return this.dir.resolve(path);
	}

	/** A path as a Groovy string literal for a build script. */
	static String groovy(Path path) {
		return "'" + path.toString().replace('\\', '/') + "'";
	}

	BuildResult build(String... args) {
		return runner(args).build();
	}

	BuildResult buildAndFail(String... args) {
		return runner(args).buildAndFail();
	}

	private GradleRunner runner(String... args) {
		List<String> arguments = new ArrayList<>(List.of(args));
		arguments.add("--stacktrace");
		GradleRunner runner = GradleRunner.create()
			.withProjectDir(this.dir.toFile())
			.withPluginClasspath()
			.withArguments(arguments);
		if (this.environment != null) {
			runner.withEnvironment(this.environment);
		}
		return runner;
	}

}
