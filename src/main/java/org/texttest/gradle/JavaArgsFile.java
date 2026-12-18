package org.texttest.gradle;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.stream.Collectors;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;

/**
 * Writes a classpath as a Java argument file, so that a TextTest configuration can run a Java
 * program with {@code interpreter:java @path/to/file}, without knowing where Gradle keeps the
 * dependencies. The paths use forward slashes and this computer's separator.
 */
@CacheableTask
public abstract class JavaArgsFile extends DefaultTask {

	/** The classpath to write; the tasks that build it run first. */
	@Classpath
	public abstract ConfigurableFileCollection getClasspath();

	/** The file to write. */
	@OutputFile
	public abstract RegularFileProperty getArgsFile();

	@TaskAction
	public void write() {
		String classpath = getClasspath().getFiles()
			.stream()
			.map(file -> file.getAbsolutePath().replace('\\', '/'))
			.collect(Collectors.joining(File.pathSeparator));
		try {
			Files.writeString(getArgsFile().get().getAsFile().toPath(), "-cp \"" + classpath + "\"\n",
					StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
