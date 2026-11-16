package net.vowkeeper.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Runs the rule-engine checks (ported from Oathbound's 37 Lua checks, plus more) under JUnit: ./gradlew test */
class EngineTest {
	@Test
	void allEngineChecksPass() {
		int fails = EngineChecks.run();
		assertEquals(0, fails, "failed checks: " + EngineChecks.failures);
	}
}
