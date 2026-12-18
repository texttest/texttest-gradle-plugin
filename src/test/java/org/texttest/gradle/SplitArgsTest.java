package org.texttest.gradle;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** {@link TextTestPlugin#splitArgs}: how {@code -PtexttestArgs} becomes separate options. */
class SplitArgsTest {

	@Test
	void splitsOnSpaces() {
		assertThat(TextTestPlugin.splitArgs("-a gui -t ^add_owner$")).containsExactly("-a", "gui", "-t", "^add_owner$");
	}

	@Test
	void runsOfWhitespaceAreOneSeparator() {
		assertThat(TextTestPlugin.splitArgs("-a  gui\t-v\nmariadb")).containsExactly("-a", "gui", "-v", "mariadb");
	}

	@Test
	void ignoresLeadingAndTrailingSpaces() {
		assertThat(TextTestPlugin.splitArgs("   -a gui   ")).containsExactly("-a", "gui");
	}

	@Test
	void emptyStringGivesNoArgs() {
		assertThat(TextTestPlugin.splitArgs("")).isEmpty();
	}

	@Test
	void onlySpacesGiveNoArgs() {
		assertThat(TextTestPlugin.splitArgs("   ")).isEmpty();
	}

	@Test
	void doubleQuotesKeepSpaces() {
		assertThat(TextTestPlugin.splitArgs("-t \"add owner\" -a gui")).containsExactly("-t", "add owner", "-a", "gui");
	}

	@Test
	void singleQuotesKeepSpaces() {
		assertThat(TextTestPlugin.splitArgs("-t 'add owner' -a gui")).containsExactly("-t", "add owner", "-a", "gui");
	}

	@Test
	void eachKindOfQuoteCanHoldTheOther() {
		assertThat(TextTestPlugin.splitArgs("\"it's\" 'say \"hi\"'")).containsExactly("it's", "say \"hi\"");
	}

	@Test
	void quotesInTheMiddleOfAWordJoinIt() {
		assertThat(TextTestPlugin.splitArgs("-t=\"add owner\"x next")).containsExactly("-t=add ownerx", "next");
	}

	@Test
	void emptyQuotesAreAnEmptyArg() {
		assertThat(TextTestPlugin.splitArgs("-x \"\" ''")).containsExactly("-x", "", "");
	}

}
