package org.texttest.gradle;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import javax.inject.Inject;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.UntrackedTask;
import org.gradle.process.ExecOperations;
import org.gradle.process.ExecResult;

/**
 * Runs TextTest in the console ({@code texttestc -con}), for people, agents and CI alike.
 * <ul>
 * <li>An empty stdin answers "continue" to the "Approve?" question for each failed test, so
 * the run never waits for a person, and approves nothing.</li>
 * <li>A failed test fails the task, and so does a selection that matches no test: TextTest
 * reports that as "Rejected Application" with exit code 0.</li>
 * <li>Every sandbox is kept by default, in {@code build/texttest-tmp/<run>/}, so a failure can
 * be read after the run instead of running it again.</li>
 * </ul>
 */
@UntrackedTask(because = "TextTest tests the system as it is now, every time")
public abstract class TextTestRun extends DefaultTask {

	private static final String REJECTED = "Rejected Application";

	/** How TextTest reports each test that ran, e.g. "S: GUI test-case add_owner succeeded on host". */
	private static final Pattern TEST_RAN = Pattern.compile("^S: .* test-case ", Pattern.MULTILINE);

	/** The console runner to start. */
	@Input
	public abstract Property<String> getExecutable();

	/** The folder holding the suites ({@code -d}). */
	@Internal
	public abstract DirectoryProperty getTestDirectory();

	/** The applications (suites) to run ({@code -a}). Empty: all of them. */
	@Input
	public abstract ListProperty<String> getApplications();

	/** The versions to run ({@code -v}), e.g. {@code mariadb}. Empty: the default version. */
	@Input
	public abstract ListProperty<String> getVersions();

	/** More options, after the others. */
	@Input
	public abstract ListProperty<String> getExtraArgs();

	/** Where TextTest makes its sandboxes ({@code TEXTTEST_TMP}). */
	@Internal
	public abstract DirectoryProperty getSandboxDirectory();

	/** Whether to keep every sandbox ({@code -keeptmp}). */
	@Input
	public abstract Property<Boolean> getKeepSandboxes();

	/** A JDK or JRE whose {@code bin} folder goes first on the tests' PATH. */
	@Internal
	public abstract DirectoryProperty getJavaHome();

	/** More environment variables for the tests. */
	@Input
	public abstract MapProperty<String, String> getEnvironment();

	@Inject
	protected abstract ExecOperations getExecOperations();

	@TaskAction
	public void run() {
		List<String> command = command();
		File sandboxes = getSandboxDirectory().get().getAsFile();
		ByteArrayOutputStream printed = new ByteArrayOutputStream();
		getLogger().info("Running {}", command);
		ExecResult result;
		try {
			result = getExecOperations().exec(spec -> {
				spec.commandLine(command);
				spec.setIgnoreExitValue(true);
				spec.environment(getEnvironment().get());
				spec.environment("TEXTTEST_TMP", sandboxes.getAbsolutePath());
				if (getJavaHome().isPresent()) {
					prependToPath(spec.getEnvironment(), new File(getJavaHome().get().getAsFile(), "bin"));
				}
				// Gradle's default stdin is empty too (in 9.9), so no test can tell this line is
				// missing: it is here so that the run never waits for an answer, whatever the default.
				spec.setStandardInput(new ByteArrayInputStream(new byte[0]));
				spec.setStandardOutput(new TeeOutputStream(System.out, printed));
				spec.setErrorOutput(new TeeOutputStream(System.err, printed));
			});
		}
		finally {
			if (getKeepSandboxes().get()) {
				getLogger().lifecycle("The tests' sandboxes are kept in {}", sandboxes);
			}
		}
		if (result.getExitValue() != 0) {
			throw new GradleException("TextTest reported failures (exit code " + result.getExitValue()
					+ "). See the differences above" + (getKeepSandboxes().get() ? ", and the sandboxes in " + sandboxes : "")
					+ ".");
		}
		// One suite can be rejected while another runs its tests: fail only when no test ran.
		String output = printed.toString(Charset.defaultCharset());
		if (output.contains(REJECTED) && !TEST_RAN.matcher(output).find()) {
			throw new GradleException("TextTest rejected a suite: no tests ran. See '" + REJECTED + "' above.");
		}
	}

	private List<String> command() {
		List<String> command = new ArrayList<>();
		command.add(getExecutable().get());
		command.add("-d");
		command.add(getTestDirectory().get().getAsFile().getAbsolutePath());
		command.add("-con");
		if (getKeepSandboxes().get()) {
			command.add("-keeptmp");
		}
		if (!getApplications().get().isEmpty()) {
			command.add("-a");
			command.add(String.join(",", getApplications().get()));
		}
		if (!getVersions().get().isEmpty()) {
			command.add("-v");
			command.add(String.join(",", getVersions().get()));
		}
		command.addAll(getExtraArgs().get());
		return command;
	}

	/**
	 * Windows calls it 'Path': use the name the environment has, or both are passed. Gradle (9.9)
	 * already ignores its case on Windows, so no test can tell this lookup is missing: it guards
	 * against that changing.
	 */
	private static void prependToPath(Map<String, Object> environment, File folder) {
		String name = environment.keySet().stream().filter(key -> key.equalsIgnoreCase("PATH")).findFirst().orElse("PATH");
		Object path = environment.get(name);
		environment.put(name, folder.getAbsolutePath() + (path == null ? "" : File.pathSeparator + path));
	}

	/** Copies what TextTest prints to the console, and keeps it to check afterwards. */
	private static final class TeeOutputStream extends OutputStream {

		private final OutputStream console;

		private final OutputStream copy;

		TeeOutputStream(OutputStream console, OutputStream copy) {
			this.console = console;
			this.copy = copy;
		}

		@Override
		public void write(int b) throws IOException {
			this.console.write(b);
			this.copy.write(b);
		}

		@Override
		public void write(byte[] b, int off, int len) throws IOException {
			this.console.write(b, off, len);
			this.copy.write(b, off, len);
		}

		@Override
		public void flush() throws IOException {
			this.console.flush();
		}

	}

}
