package net.vowkeeper.core;

/**
 * Task titles and descriptions are user data. Before they reach the screen, chat or any structured string,
 * strip Minecraft's formatting character (section sign) and control characters, so a title can never recolour,
 * obfuscate or break the UI (lesson 1 from the Luanti port).
 */
public final class Text {
	private Text() {}

	public static String safe(String s) {
		if (s == null) return "";
		StringBuilder b = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			char ch = s.charAt(i);
			if (ch == '§') { i++; continue; } // drop the code and the character after it
			if (ch == '\n' || ch == '\r' || ch == '\t') { b.append(' '); continue; }
			if (Character.isISOControl(ch)) continue;
			b.append(ch);
		}
		String out = b.toString().trim();
		return out.length() > 200 ? out.substring(0, 200) : out;
	}

	/** true when a string is safe to draw (used by the tests' validator) */
	public static boolean isSafe(String s) {
		if (s == null) return true;
		for (int i = 0; i < s.length(); i++) {
			char ch = s.charAt(i);
			if (ch == '§' || Character.isISOControl(ch)) return false;
		}
		return true;
	}
}
