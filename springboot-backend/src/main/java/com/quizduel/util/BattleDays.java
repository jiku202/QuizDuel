package com.quizduel.util;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.quizduel.exception.ApiException;

/**
 * The days of the week a section's battles repeat on, stored as "MON,WED,FRI" (empty = no repeat).
 * The API sends and receives them as a list: ["MON","WED","FRI"].
 */
public final class BattleDays {
    private BattleDays() {}

    private static final List<DayOfWeek> ORDER = Arrays.asList(DayOfWeek.values()); // MON..SUN

    private static String code(DayOfWeek d) {
        return d.name().substring(0, 3);
    }

    /** Validates a list from the client and returns the stored form, in Mon..Sun order. */
    public static String toStored(List<String> days) {
        if (days == null) return "";
        Set<DayOfWeek> set = EnumSet.noneOf(DayOfWeek.class);
        for (String raw : days) {
            DayOfWeek match = null;
            if (raw != null) {
                String c = raw.trim().toUpperCase(Locale.ROOT);
                for (DayOfWeek d : ORDER) if (c.length() >= 3 && d.name().startsWith(c)) match = d;
            }
            if (match == null) throw ApiException.badRequest("battleDays must use MON, TUE, WED, THU, FRI, SAT, SUN");
            set.add(match);
        }
        List<String> out = new ArrayList<>();
        for (DayOfWeek d : ORDER) if (set.contains(d)) out.add(code(d));
        return String.join(",", out);
    }

    public static List<String> toList(String stored) {
        List<String> out = new ArrayList<>();
        if (stored == null || stored.isBlank()) return out;
        for (String s : stored.split(",")) if (!s.isBlank()) out.add(s.trim());
        return out;
    }

    public static boolean includes(String stored, DayOfWeek day) {
        return toList(stored).contains(code(day));
    }

    public static boolean hasWeekend(String stored) {
        return includes(stored, DayOfWeek.SATURDAY) || includes(stored, DayOfWeek.SUNDAY);
    }
}
