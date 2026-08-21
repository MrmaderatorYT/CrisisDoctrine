package com.ccs.crisisdoctrine.model;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Where the republic stands with each foreign power.
 *
 * <p>Attitude runs −100..100 and moves on its own in response to how the country is being run: a
 * power that wants stability warms as stability rises, one that wants weakness cools. So diplomacy
 * is not a separate minigame bolted on — it reads the same numbers the rest of the campaign is
 * about, and the player's domestic choices are already diplomatic choices before they open the
 * screen.</p>
 *
 * <p>Sponsorship is the sharp end: a hostile power funds an insurgency, and which one it funds is
 * hidden until intelligence is good enough to name it. That makes the Intelligence branch pay off
 * in a second place.</p>
 */
public final class DiplomacyState {

    public static final int MIN_ATTITUDE = -100;
    public static final int MAX_ATTITUDE = 100;

    /** Below this a power will consider funding the republic's enemies. */
    public static final int HOSTILE_THRESHOLD = -35;

    private final Map<ForeignPower, Double> attitude = new EnumMap<>(ForeignPower.class);

    /** Agreement id → day it lapses. */
    private final Map<String, Long> activeAgreements = new LinkedHashMap<>();

    /** Power → id of the faction it is funding, if any. */
    private final Map<ForeignPower, String> sponsorship = new EnumMap<>(ForeignPower.class);

    /** Powers whose sponsorship the player has actually proven. */
    private final Map<ForeignPower, Boolean> sponsorshipExposed = new EnumMap<>(ForeignPower.class);

    private int internationalPressure;
    private int marketBlockedDays;
    private int aidSuspendedDays;
    private int securityGuaranteeDays;
    private int espionageNetworkDays;

    public DiplomacyState() {
        for (ForeignPower power : ForeignPower.values()) {
            attitude.put(power, 0.0);
        }
    }

    public DiplomacyState(DiplomacyState other) {
        attitude.putAll(other.attitude);
        activeAgreements.putAll(other.activeAgreements);
        sponsorship.putAll(other.sponsorship);
        sponsorshipExposed.putAll(other.sponsorshipExposed);
        internationalPressure = other.internationalPressure;
        marketBlockedDays = other.marketBlockedDays;
        aidSuspendedDays = other.aidSuspendedDays;
        securityGuaranteeDays = other.securityGuaranteeDays;
        espionageNetworkDays = other.espionageNetworkDays;
    }

    public double getAttitude(ForeignPower power) {
        Double value = attitude.get(power);
        return value == null ? 0.0 : value;
    }

    public int getAttitudePercent(ForeignPower power) {
        return (int) Math.round(getAttitude(power));
    }

    public void changeAttitude(ForeignPower power, double delta) {
        attitude.put(power, Math.max(MIN_ATTITUDE,
                Math.min(MAX_ATTITUDE, getAttitude(power) + delta)));
    }

    public boolean isHostile(ForeignPower power) {
        return getAttitude(power) <= HOSTILE_THRESHOLD;
    }

    public boolean hasAgreement(String agreementId) {
        return activeAgreements.containsKey(agreementId);
    }

    public Long agreementExpiry(String agreementId) {
        return activeAgreements.get(agreementId);
    }

    public void signAgreement(String agreementId, long expiryDay) {
        activeAgreements.put(agreementId, expiryDay);
    }

    public void endAgreement(String agreementId) {
        activeAgreements.remove(agreementId);
    }

    public Map<String, Long> getActiveAgreements() {
        return Collections.unmodifiableMap(activeAgreements);
    }

    public String getSponsoredFaction(ForeignPower power) {
        return sponsorship.get(power);
    }

    public void setSponsoredFaction(ForeignPower power, String factionId) {
        if (factionId == null) {
            sponsorship.remove(power);
            sponsorshipExposed.remove(power);
        } else {
            sponsorship.put(power, factionId);
        }
    }

    /**
     * Whether the player can prove who is paying.
     *
     * <p>Unexposed sponsorship still has its full mechanical effect — the money arrives either way.
     * What intelligence buys is the ability to name it, which is what makes confronting a power
     * possible at all.</p>
     */
    public boolean isSponsorshipExposed(ForeignPower power) {
        return Boolean.TRUE.equals(sponsorshipExposed.get(power));
    }

    public void exposeSponsorship(ForeignPower power) {
        sponsorshipExposed.put(power, Boolean.TRUE);
    }

    public Map<ForeignPower, String> getSponsorships() {
        return Collections.unmodifiableMap(sponsorship);
    }

    public int getInternationalPressure() { return internationalPressure; }
    public void changeInternationalPressure(int delta) {
        internationalPressure = Math.max(0, Math.min(100, internationalPressure + delta));
    }
    public int getMarketBlockedDays() { return marketBlockedDays; }
    public int getAidSuspendedDays() { return aidSuspendedDays; }
    public int getSecurityGuaranteeDays() { return securityGuaranteeDays; }
    public int getEspionageNetworkDays() { return espionageNetworkDays; }
    public void blockMarkets(int days) { marketBlockedDays = Math.max(marketBlockedDays, days); }
    public void suspendAid(int days) { aidSuspendedDays = Math.max(aidSuspendedDays, days); }
    public void grantSecurityGuarantee(int days) { securityGuaranteeDays = Math.max(securityGuaranteeDays, days); }
    public void establishEspionageNetwork(int days) { espionageNetworkDays = Math.max(espionageNetworkDays, days); }
    public void ageConsequences() {
        if (marketBlockedDays > 0) marketBlockedDays--;
        if (aidSuspendedDays > 0) aidSuspendedDays--;
        if (securityGuaranteeDays > 0) securityGuaranteeDays--;
        if (espionageNetworkDays > 0) espionageNetworkDays--;
        if (internationalPressure > 0) internationalPressure--;
    }

    /** Used by the save codec, which restores every map verbatim. */
    public void restore(Map<ForeignPower, Double> attitudes, Map<String, Long> agreements,
                        Map<ForeignPower, String> sponsors, Map<ForeignPower, Boolean> exposed) {
        attitude.clear();
        attitude.putAll(attitudes);
        for (ForeignPower power : ForeignPower.values()) {
            attitude.putIfAbsent(power, 0.0);
        }
        activeAgreements.clear();
        activeAgreements.putAll(agreements);
        sponsorship.clear();
        sponsorship.putAll(sponsors);
        sponsorshipExposed.clear();
        sponsorshipExposed.putAll(exposed);
    }

    public void restoreConsequences(int pressure, int marketDays, int aidDays, int securityDays,
                                    int espionageDays) {
        internationalPressure = Math.max(0, Math.min(100, pressure));
        marketBlockedDays = Math.max(0, marketDays);
        aidSuspendedDays = Math.max(0, aidDays);
        securityGuaranteeDays = Math.max(0, securityDays);
        espionageNetworkDays = Math.max(0, espionageDays);
    }
}
