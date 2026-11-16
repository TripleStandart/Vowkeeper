package net.vowkeeper.core;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Dates and times in the player's local zone, with Super Productivity's day-rollover hour. */
public final class Days {
	private Days() {}

	public static final long HOUR = 3600000L, DAY = 86400000L;

	/** logical day key ("yyyy-MM-dd") for a moment, shifted back by the rollover hour */
	public static String dayKey(long ms, int rollover, ZoneId zone) {
		return Instant.ofEpochMilli(ms - rollover * HOUR).atZone(zone).toLocalDate().toString();
	}

	/** end of a logical day in ms (the next day's rollover hour, local time) */
	public static long endOfDay(String key, int rollover, ZoneId zone) {
		return LocalDate.parse(key).plusDays(1).atTime(rollover, 0).atZone(zone).toInstant().toEpochMilli();
	}

	public static String addDays(String key, int n) { return LocalDate.parse(key).plusDays(n).toString(); }

	/** 0 = Sunday .. 6 = Saturday */
	public static int dow(String key) { return LocalDate.parse(key).getDayOfWeek().getValue() % 7; }

	/** weeks start on Monday; the key is that Monday's date */
	public static String weekKey(String key) {
		LocalDate d = LocalDate.parse(key);
		return d.minusDays(d.getDayOfWeek().getValue() - DayOfWeek.MONDAY.getValue()).toString();
	}

	public static String monthKey(String key) { return key.substring(0, 7); }

	public static String monthStart(String key) { return LocalDate.parse(key).withDayOfMonth(1).toString(); }

	public static String monthEnd(String key) {
		LocalDate d = LocalDate.parse(key);
		return d.withDayOfMonth(d.lengthOfMonth()).toString();
	}

	/** whole days from a to b (b later = positive) */
	public static int daysBetween(String a, String b) {
		return (int) java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(a), LocalDate.parse(b));
	}

	/** "in 2h 13m", "3d 4h overdue" */
	public static String countdown(long ms) {
		boolean over = ms < 0;
		String txt = span(ms);
		return over ? txt + " overdue" : "in " + txt;
	}

	/** short duration without the "in" */
	public static String span(long ms) {
		long s = Math.abs(ms) / 1000;
		long d = s / 86400, h = s % 86400 / 3600, m = s % 3600 / 60;
		if (d >= 1) return d + "d " + h + "h";
		if (h >= 1) return h + "h " + m + "m";
		return Math.max(1, m) + "m";
	}

	public static String shortDate(long ms, ZoneId zone) {
		return DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH).format(Instant.ofEpochMilli(ms).atZone(zone));
	}

	public static String clock(long ms, ZoneId zone) {
		return DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).format(Instant.ofEpochMilli(ms).atZone(zone));
	}
}
