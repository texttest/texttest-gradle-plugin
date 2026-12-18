package org.texttest.gradle;

import java.util.ArrayList;
import java.util.List;

import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.jvm.toolchain.JavaToolchainService;

/**
 * Plugin {@code org.texttest}: adds the {@code texttest { }} block and a {@code texttest} task
 * that runs every suite in {@code src/test/texttest}. More runs (one suite, another version)
 * are tasks of type {@link TextTestRun}; they share the block's settings.
 */
public class TextTestPlugin implements Plugin<Project> {

	public static final String TASK_NAME = "texttest";

	public static final String ARGS_PROPERTY = "texttestArgs";

	@Override
	public void apply(Project project) {
		TextTestExtension extension = project.getExtensions().create("texttest", TextTestExtension.class);
		extension.getExecutable().convention("texttestc");
		extension.getTestDirectory().convention(project.getLayout().getProjectDirectory().dir("src/test/texttest"));
		extension.getSandboxDirectory().convention(project.getLayout().getBuildDirectory().dir("texttest-tmp"));
		extension.getKeepSandboxes().convention(true);
		extension.getExtraArgs()
			.convention(project.getProviders().gradleProperty(ARGS_PROPERTY).map(TextTestPlugin::splitArgs).orElse(List.of()));

		project.getPlugins().withType(JavaPlugin.class, java -> {
			JavaToolchainService toolchains = project.getExtensions().getByType(JavaToolchainService.class);
			JavaPluginExtension javaExtension = project.getExtensions().getByType(JavaPluginExtension.class);
			extension.getJavaHome()
				.convention(toolchains.launcherFor(javaExtension.getToolchain())
					.map(launcher -> launcher.getMetadata().getInstallationPath()));
		});

		project.getTasks().withType(TextTestRun.class).configureEach(task -> {
			task.setGroup("verification");
			task.getExecutable().convention(extension.getExecutable());
			task.getTestDirectory().convention(extension.getTestDirectory());
			task.getSandboxDirectory().convention(extension.getSandboxDirectory());
			task.getKeepSandboxes().convention(extension.getKeepSandboxes());
			task.getJavaHome().convention(extension.getJavaHome());
			task.getExtraArgs().convention(extension.getExtraArgs());
		});

		project.getTasks().register(TASK_NAME, TextTestRun.class, task -> task
			.setDescription("Runs the TextTest suites in " + project.relativePath(extension.getTestDirectory().get())
					+ "."));
	}

	/** Splits a command line on spaces, keeping what's in single or double quotes together. */
	static List<String> splitArgs(String line) {
		List<String> args = new ArrayList<>();
		StringBuilder current = new StringBuilder();
		boolean inArg = false;
		char quote = 0;
		for (char c : line.toCharArray()) {
			if (quote != 0) {
				if (c == quote) {
					quote = 0;
				}
				else {
					current.append(c);
				}
			}
			else if (c == '"' || c == '\'') {
				quote = c;
				inArg = true;
			}
			else if (Character.isWhitespace(c)) {
				if (inArg) {
					args.add(current.toString());
					current.setLength(0);
					inArg = false;
				}
			}
			else {
				current.append(c);
				inArg = true;
			}
		}
		if (inArg) {
			args.add(current.toString());
		}
		return args;
	}

}
