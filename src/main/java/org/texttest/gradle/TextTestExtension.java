package org.texttest.gradle;

import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;

/**
 * The {@code texttest { }} block: settings shared by every {@link TextTestRun} task in the
 * project. Each task can still override any of them.
 */
public abstract class TextTestExtension {

	/** The console runner to start. Default: {@code texttestc}, from the PATH. */
	public abstract Property<String> getExecutable();

	/** The folder holding the suites, passed as {@code -d}. Default: {@code src/test/texttest}. */
	public abstract DirectoryProperty getTestDirectory();

	/** Where TextTest makes its sandboxes ({@code TEXTTEST_TMP}). Default: {@code build/texttest-tmp}. */
	public abstract DirectoryProperty getSandboxDirectory();

	/**
	 * Whether to keep every sandbox, passed or failed ({@code -keeptmp}), so that a failure can
	 * be investigated after the run. Default: true.
	 */
	public abstract Property<Boolean> getKeepSandboxes();

	/**
	 * A JDK or JRE whose {@code bin} folder is put first on the tests' PATH, so that a
	 * configuration saying {@code interpreter:java} gets the right Java. Default, in a Java
	 * project: the project's toolchain (the JVM running Gradle, when none is set).
	 */
	public abstract DirectoryProperty getJavaHome();

	/**
	 * More options for every run, after the task's own. Default: the Gradle property
	 * {@code texttestArgs}, split like a command line, e.g.
	 * {@code -PtexttestArgs="-a gui -t ^add_owner$"}.
	 */
	public abstract ListProperty<String> getExtraArgs();

}
