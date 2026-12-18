package org.texttest.gradle;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Stands in for {@code texttestc}, so that most tests need no TextTest. {@link #install} writes a
 * script that runs {@link #main} with this JVM, by its full path, so the PATH the task gives the
 * process doesn't change which Java runs the fake.
 * <p>
 * The fake records what it was given in a file ({@link Record}), then prints
 * {@value #STDOUT} to stdout and {@value #STDERR} to stderr, and exits with {@value #EXIT}:
 * environment variables the test sets with the task's {@code environment}.
 */
public final class FakeTextTest {

	public static final String EXIT = "FAKE_EXIT";

	public static final String STDOUT = "FAKE_STDOUT";

	public static final String STDERR = "FAKE_STDERR";

	private FakeTextTest() {
	}

	public static void main(String[] args) throws IOException {
		long stdinBytes = countBytes(System.in);
		List<String> lines = new ArrayList<>();
		for (String arg : args) {
			lines.add("arg=" + arg);
		}
		lines.add("cwd=" + new File("").getAbsolutePath());
		lines.add("TEXTTEST_TMP=" + System.getenv().getOrDefault("TEXTTEST_TMP", ""));
		String path = System.getenv("PATH"); // any case on Windows
		lines.add("path=" + (path == null ? "" : path));
		lines.add("pathVariables=" + System.getenv().keySet().stream().filter(k -> k.equalsIgnoreCase("PATH")).count());
		lines.add("stdinBytes=" + stdinBytes);
		for (Map.Entry<String, String> variable : System.getenv().entrySet()) {
			if (variable.getKey().startsWith("FAKE_TEST_")) {
				lines.add("env." + variable.getKey() + "=" + variable.getValue());
			}
		}
		Files.write(Path.of(System.getProperty("fake.record")), lines, StandardCharsets.UTF_8);

		String stdout = System.getenv(STDOUT);
		if (stdout != null) {
			System.out.println(stdout);
		}
		String stderr = System.getenv(STDERR);
		if (stderr != null) {
			System.err.println(stderr);
		}
		System.out.flush();
		System.err.flush();
		System.exit(Integer.parseInt(System.getenv().getOrDefault(EXIT, "0")));
	}

	private static long countBytes(InputStream in) throws IOException {
		long count = 0;
		byte[] buffer = new byte[8192];
		for (int read; (read = in.read(buffer)) != -1;) {
			count += read;
		}
		return count;
	}

	/**
	 * Writes the fake runner into {@code folder}: a {@code .cmd} file on Windows, an executable
	 * {@code sh} script elsewhere. Returns the script, to use as {@code texttest.executable}; the
	 * fake records each run in {@code record}.
	 */
	public static Path install(Path folder, Path record) throws IOException {
		String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
		String classes = classesFolder();
		String main = FakeTextTest.class.getName();
		if (isWindows()) {
			Path script = folder.resolve("fake-texttestc.cmd");
			Files.writeString(script, "@\"" + java + "\" -Dfake.record=\"" + record + "\" -cp \"" + classes + "\" " + main
					+ " %*\r\n@exit /b %ERRORLEVEL%\r\n", StandardCharsets.UTF_8);
			return script;
		}
		Path script = folder.resolve("fake-texttestc");
		Files.writeString(script, "#!/bin/sh\nexec '" + java + "' '-Dfake.record=" + record + "' -cp '" + classes + "' " + main
				+ " \"$@\"\n", StandardCharsets.UTF_8);
		if (!script.toFile().setExecutable(true)) {
			throw new IOException("Could not make " + script + " executable");
		}
		return script;
	}

	public static boolean isWindows() {
		return System.getProperty("os.name").toLowerCase().startsWith("windows");
	}

	private static String classesFolder() {
		try {
			return Path.of(FakeTextTest.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
		}
		catch (URISyntaxException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/** What the fake was given, read back from its record file. */
	public record Record(List<String> args, String workingDirectory, String texttestTmp, List<String> path,
			int pathVariables, long stdinBytes, Map<String, String> environment) {

		public String pathFirst() {
			return this.path.isEmpty() ? "" : this.path.get(0);
		}

		public static Record read(Path file) {
			List<String> lines;
			try {
				lines = Files.readAllLines(file, StandardCharsets.UTF_8);
			}
			catch (IOException ex) {
				throw new UncheckedIOException("The fake TextTest didn't run: no " + file, ex);
			}
			List<String> args = new ArrayList<>();
			Map<String, String> values = new java.util.HashMap<>();
			Map<String, String> environment = new java.util.HashMap<>();
			for (String line : lines) {
				int equals = line.indexOf('=');
				String key = line.substring(0, equals);
				String value = line.substring(equals + 1);
				if (key.equals("arg")) {
					args.add(value);
				}
				else if (key.startsWith("env.")) {
					environment.put(key.substring(4), value);
				}
				else {
					values.put(key, value);
				}
			}
			return new Record(args, values.get("cwd"), values.get("TEXTTEST_TMP"),
					List.of(values.get("path").split(File.pathSeparator, -1)),
					Integer.parseInt(values.get("pathVariables")), Long.parseLong(values.get("stdinBytes")), environment);
		}

	}

}
