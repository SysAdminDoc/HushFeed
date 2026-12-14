/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.spoof.sim;

import android.content.Context;
import android.os.Build;

import androidx.annotation.Nullable;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.spoof.region.RegionSpoof;

/**
 * What each region signal says while the SIM or region spoof is on, for the check card at the
 * top of the Region page (#688): the SIM country, the country of the operator code, the country
 * Match locale and timezone uses, a typed time zone's country, and the store region TikTok's
 * network stack saved for itself.
 *
 * <p>Everything is read on the phone, from Hushfeed's settings and TikTok's own preferences
 * file. There's no IP lookup and no request of any kind: the store region is the server's answer
 * TikTok already keeps, which the store switch changes only where TikTok reads it, never in the
 * file.
 *
 * <p>With the network stack on the real SIM (the default since #415), TikTok's servers place the
 * phone where it really is, so a store region apart from the preset is how it's meant to work.
 * Only Hushfeed's own signals naming different countries count as a mismatch.
 */
public final class RegionSignals {
    /** How the signals read together. */
    public enum Verdict {
        /** Every signal that says something names one country. */
        MATCH,
        /** The servers are told the real SIM, so their store region follows the real country. */
        NORMAL_DIFFERENCE,
        /** The servers are told the preset, and their store region still names another country. */
        SERVERS_KEPT,
        /** Hushfeed's own signals name more than one country. */
        LOCAL_MISMATCH
    }

    /** The SIM spoof's country in capitals, or "" while the SIM spoof is off. */
    public final String simCountry;
    /** The operator code the SIM spoof gives, or "" while it's off or the code isn't one. */
    public final String operatorCode;
    /** The country of the operator code's MCC by the preset list, or "" for an MCC it lacks. */
    public final String operatorCountry;
    /** The country Match locale and timezone puts TikTok in, or "" while it's off. */
    public final String regionCountry;
    /** A typed time zone as the zone table spells it, or "" for none or while the region spoof is off. */
    public final String timeZone;
    /** That zone's country, or "" for a zone with none (Etc/UTC) or one that can't be read. */
    public final String timeZoneCountry;
    /** The store region TikTok saved, in capitals, or "" while it has none. */
    public final String storeRegion;
    /** Where TikTok got it: uid (the account), did (the device) or local (the phone), or "". */
    public final String storeSource;
    /** Whether TikTok's network stack is told the preset rather than the phone's own SIM. */
    public final boolean serversSeePreset;
    public final Verdict verdict;

    private RegionSignals(String simCountry, String operatorCode, String operatorCountry,
            String regionCountry, String timeZone, String timeZoneCountry, String storeRegion,
            String storeSource, boolean serversSeePreset) {
        this.simCountry = simCountry;
        this.operatorCode = operatorCode;
        this.operatorCountry = operatorCountry;
        this.regionCountry = regionCountry;
        this.timeZone = timeZone;
        this.timeZoneCountry = timeZoneCountry;
        this.storeRegion = storeRegion;
        this.storeSource = storeSource;
        this.serversSeePreset = serversSeePreset;
        this.verdict = verdict(localCountries(), storeRegion, serversSeePreset);
    }

    /** Whether the SIM spoof is on in a bundle with its patch. */
    public static boolean simSpoofOn() {
        return SettingsStatus.simSpoofEnabled && Settings.SIM_SPOOF.savedValue();
    }

    /**
     * Whether Match locale and timezone is on in a bundle with its patch. It does nothing
     * without Override SIM details on as well, so it counts only then.
     */
    public static boolean regionSpoofOn() {
        return SettingsStatus.regionSpoofEnabled && Settings.SIM_SPOOF.savedValue()
                && Settings.REGION_SPOOF.savedValue();
    }

    /** Whether there's anything for the card to say: one of the spoofs is on. */
    public static boolean anySpoofOn() {
        return simSpoofOn() || regionSpoofOn();
    }

    /** The signals now. With no context, TikTok's store region reads as not saved. */
    public static RegionSignals read(@Nullable Context context) {
        boolean sim = simSpoofOn();
        boolean region = regionSpoofOn();
        String country = country(Settings.SIM_SPOOF_ISO.savedValue());
        String operatorCode = "";
        String operatorCountry = "";
        if (sim) {
            String code = Settings.SIMSPOOF_MCCMNC.savedValue();
            code = code == null ? "" : code.trim();
            if (SpoofSimPatch.validMccMnc(code)) {
                operatorCode = code;
                operatorCountry = mccCountry(code);
            }
        }
        String zone = "";
        String zoneCountry = "";
        if (region) {
            String name = RegionSpoof.timeZoneName(Settings.SIM_SPOOF_TIME_ZONE.savedValue());
            if (name != null) {
                zone = name;
                zoneCountry = zoneCountry(name);
            }
        }
        String[] store = context == null ? null : ImageLoads.storeRegion(context);
        return new RegionSignals(
                sim ? country : "",
                operatorCode,
                operatorCountry,
                region ? country : "",
                zone,
                zoneCountry,
                store == null ? "" : store[0],
                store == null ? "" : store[1],
                sim && NetworkStackSim.keptReason() != null);
    }

    /** The countries Hushfeed's own signals name, each once, in the card's order. */
    Set<String> localCountries() {
        Set<String> countries = new LinkedHashSet<>();
        for (String code : new String[]{simCountry, operatorCountry, regionCountry, timeZoneCountry}) {
            if (!code.isEmpty()) countries.add(code);
        }
        return countries;
    }

    static Verdict verdict(Set<String> local, String store, boolean serversSeePreset) {
        if (local.size() > 1) return Verdict.LOCAL_MISMATCH;
        if (store.isEmpty() || local.isEmpty() || local.contains(store)) return Verdict.MATCH;
        return serversSeePreset ? Verdict.SERVERS_KEPT : Verdict.NORMAL_DIFFERENCE;
    }

    /**
     * The country of an operator code's MCC, its first three digits, by the preset list, or ""
     * when no preset has that MCC. The list has one operator per country, so a country with
     * several MCCs is only known by the one its preset uses.
     */
    static String mccCountry(String mccMnc) {
        if (mccMnc == null || mccMnc.length() < 3) return "";
        String mcc = mccMnc.substring(0, 3);
        for (SimPreset preset : SimPresets.PRESETS) {
            if (preset.mccMnc.startsWith(mcc)) return preset.iso.toUpperCase(Locale.ROOT);
        }
        return "";
    }

    /** The country a zone belongs to by the zone table, or "" for one with none or before Android 7. */
    static String zoneCountry(String zone) {
        if (Build.VERSION.SDK_INT < 24) return "";
        try {
            return country(android.icu.util.TimeZone.getRegion(zone));
        } catch (RuntimeException unknown) {
            return "";
        }
    }

    /** A real two-letter country in capitals, or "" for anything else (ICU's "001" included). */
    private static String country(@Nullable String value) {
        return value != null && RegionSpoof.validCountry(value) ? value.trim().toUpperCase(Locale.ROOT) : "";
    }
}
