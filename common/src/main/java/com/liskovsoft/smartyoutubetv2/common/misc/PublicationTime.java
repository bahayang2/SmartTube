package com.liskovsoft.smartyoutubetv2.common.misc;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;

public final class PublicationTime {
    private PublicationTime() {}

    public static String format(long millis) {
        return format(millis, System.currentTimeMillis(), ZoneId.systemDefault());
    }

    public static String format(long millis, long now, ZoneId zone) {
        if (millis <= 0 || millis > now) return null;
        long minutes = (now - millis) / 60_000;
        LocalDate date = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate();
        Period age = date.until(Instant.ofEpochMilli(now).atZone(zone).toLocalDate());
        String relative;
        if (minutes == 0) relative = "剛剛";
        else if (minutes < 60) relative = minutes + " 分鐘前";
        else if (minutes < 1440) relative = minutes / 60 + " 小時前";
        else if (age.getYears() > 0) relative = age.getYears() + " 年前";
        else if (age.getMonths() > 0) relative = age.getMonths() + " 個月前";
        else relative = Math.max(1, age.getDays()) + " 天前";
        return relative + " 發布 · " + date;
    }
}
