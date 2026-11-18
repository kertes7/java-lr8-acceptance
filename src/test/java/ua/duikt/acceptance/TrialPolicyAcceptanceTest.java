package ua.duikt.acceptance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import ua.vendor.trial.TrialPolicy;
import ua.vendor.trial.Vendor;

/**
 * Приймальні тести модуля підрядника TrialPolicy (варіант 0, стрімінг) — за специфікацією, без коду збірок.
 *
 * Специфікація: пробний період — 7 календарних днів з дня реєстрації ВКЛЮЧНО (реєстрація 1-го → період 1–7).
 * Поки період триває, а також якщо підписку скасовано не пізніше його останнього дня, списання 0 грн,
 * інакше 199 грн. Некоректно (IllegalArgumentException): дата реєстрації відсутня або в майбутньому,
 * скасування раніше реєстрації. «Сьогодні» — за київським часом.
 *
 * Усі тести працюють з фіксованим годинником (Clock.fixed, зона Europe/Kyiv): від поточної дати,
 * часового поясу комп'ютера та порядку запуску вони не залежать (JVM запускається з іншою зоною — див. pom.xml).
 */
class TrialPolicyAcceptanceTest {

    private static final ZoneId KYIV = ZoneId.of("Europe/Kyiv");
    private static final int BUILD = Integer.getInteger("build", 1);

    /** Політика, для якої «сьогодні» — задана дата, 12:00 за Києвом. */
    private static TrialPolicy policyOn(String todayIso) {
        return policyAtKyiv(todayIso + "T12:00:00");
    }

    /** Політика з точним київським місцевим часом, напр. "2026-11-08T00:00:01". */
    private static TrialPolicy policyAtKyiv(String localDateTime) {
        Instant instant = LocalDateTime.parse(localDateTime).atZone(KYIV).toInstant();
        return Vendor.build(BUILD, Clock.fixed(instant, KYIV));
    }

    /** Політика за моментом у UTC; зона годинника — Київ. */
    private static TrialPolicy policyAtUtc(String utcInstant) {
        return Vendor.build(BUILD, Clock.fixed(Instant.parse(utcInstant), KYIV));
    }

    private static LocalDate d(String iso) {
        return iso == null ? null : LocalDate.parse(iso);
    }

    // ---------- 1. Тривання пробного періоду (без скасування) ----------

    @ParameterizedTest(name = "реєстрація {0}, сьогодні {1}, без скасування → {2} грн")
    @CsvSource({
            "2026-11-01, 2026-11-01, 0",     // 1-й день періоду (день реєстрації включно)
            "2026-11-01, 2026-11-02, 0",     // 2-й день
            "2026-11-01, 2026-11-06, 0",     // 6-й день
            "2026-11-01, 2026-11-07, 0",     // 7-й день — останній день періоду
            "2026-11-01, 2026-11-08, 199",   // 8-й день — період закінчився
            "2026-11-01, 2026-11-09, 199",
            "2026-11-01, 2027-03-01, 199"    // багато місяців потому
    })
    @DisplayName("Пробний період без скасування: межа 7-го/8-го дня")
    void trialWithoutCancellation(String registered, String today, int expected) {
        assertEquals(expected, policyOn(today).chargeAmount(d(registered), null));
    }

    // ---------- 2. Скасування відносно останнього дня періоду ----------

    @ParameterizedTest(name = "реєстрація 2026-11-01, скасовано {0}, сьогодні 2026-12-15 → {1} грн")
    @CsvSource({
            "2026-11-01, 0",     // скасовано в день реєстрації
            "2026-11-04, 0",     // скасовано посеред періоду
            "2026-11-06, 0",     // за день до кінця періоду
            "2026-11-07, 0",     // у ОСТАННІЙ день періоду («не пізніше останнього дня») — безкоштовно
            "2026-11-08, 199",   // наступного дня після періоду — списання
            "2026-11-20, 199"    // значно пізніше
    })
    @DisplayName("Скасування: не пізніше останнього дня періоду → 0, пізніше → 199")
    void cancellationBoundary(String cancelled, int expected) {
        assertEquals(expected, policyOn("2026-12-15").chargeAmount(d("2026-11-01"), d(cancelled)));
    }

    @Test
    @DisplayName("Не скасовано й період завершено → 199")
    void notCancelledAfterTrialIsCharged() {
        assertEquals(199, policyOn("2026-12-15").chargeAmount(d("2026-11-01"), null));
    }

    @Test
    @DisplayName("Скасування в 8-й день, сьогодні теж 8-й день → 199")
    void cancelledOnDayEightSameDay() {
        assertEquals(199, policyOn("2026-11-08").chargeAmount(d("2026-11-01"), d("2026-11-08")));
    }

    @Test
    @DisplayName("Скасовано в останній день періоду, сьогодні той самий день → 0")
    void cancelledOnLastDaySameDay() {
        assertEquals(0, policyOn("2026-11-07").chargeAmount(d("2026-11-01"), d("2026-11-07")));
    }

    @Test
    @DisplayName("Реєстрація сьогодні (допустима, не «майбутнє») → 0")
    void registeredToday() {
        assertEquals(0, policyOn("2026-11-18").chargeAmount(d("2026-11-18"), null));
    }

    // ---------- 3. Календарні межі: місяць, рік, високосний рік ----------

    @ParameterizedTest(name = "реєстрація {0}, сьогодні {1} → {2} грн")
    @CsvSource({
            // перехід через кінець місяця: 28.10 … 03.11 — 7 днів
            "2026-10-28, 2026-11-03, 0",
            "2026-10-28, 2026-11-04, 199",
            // перехід через кінець року: 28.12 … 03.01
            "2026-12-28, 2027-01-03, 0",
            "2026-12-28, 2027-01-04, 199",
            // високосний 2028: 26.02, 27.02, 28.02, 29.02, 01.03, 02.03, 03.03
            "2028-02-26, 2028-03-03, 0",
            "2028-02-26, 2028-03-04, 199",
            // невисокосний 2027: 25.02 … 03.03
            "2027-02-25, 2027-03-03, 0",
            "2027-02-25, 2027-03-04, 199"
    })
    @DisplayName("Період через межі місяця, року та лютого (високосного й ні)")
    void calendarBoundaries(String registered, String today, int expected) {
        assertEquals(expected, policyOn(today).chargeAmount(d(registered), null));
    }

    // ---------- 4. Час доби та київський часовий пояс ----------

    @Test
    @DisplayName("23:59:59 за Києвом 7-го дня — ще останній день періоду → 0")
    void justBeforeMidnightKyivOnLastDay() {
        assertEquals(0, policyAtKyiv("2026-11-07T23:59:59").chargeAmount(d("2026-11-01"), null));
    }

    @Test
    @DisplayName("00:00:01 за Києвом 8-го дня — період закінчився → 199")
    void justAfterMidnightKyivOnDayEight() {
        assertEquals(199, policyAtKyiv("2026-11-08T00:00:01").chargeAmount(d("2026-11-01"), null));
    }

    @Test
    @DisplayName("Зима (UTC+2): 22:30 UTC = 00:30 за Києвом 8-го дня → 199 (за UTC ще 7-й)")
    void kyivWinterDateDiffersFromUtc() {
        assertEquals(199, policyAtUtc("2026-11-07T22:30:00Z").chargeAmount(d("2026-11-01"), null));
    }

    @Test
    @DisplayName("Літо (UTC+3, DST): 21:30 UTC = 00:30 за Києвом 8-го дня → 199 (при зсуві +2 було б ще 7-е)")
    void kyivSummerDateUsesDst() {
        assertEquals(199, policyAtUtc("2026-06-07T21:30:00Z").chargeAmount(d("2026-06-01"), null));
    }

    @Test
    @DisplayName("Літо: 20:30 UTC = 23:30 за Києвом 7-го дня → ще 0")
    void kyivSummerLastDayEvening() {
        assertEquals(0, policyAtUtc("2026-06-07T20:30:00Z").chargeAmount(d("2026-06-01"), null));
    }

    @Test
    @DisplayName("Реєстрація «сьогодні» за Києвом, хоч за UTC ще вчора → допустима")
    void registeredTodayKyivButTomorrowInUtc() {
        // 23:30 UTC 10.11 = 01:30 за Києвом 11.11; реєстрація 11.11 — не майбутнє
        assertEquals(0, policyAtUtc("2026-11-10T23:30:00Z").chargeAmount(d("2026-11-11"), null));
    }

    // ---------- 5. Некоректні аргументи ----------

    @Test
    @DisplayName("Дата реєстрації відсутня → IllegalArgumentException")
    void registeredNull() {
        TrialPolicy p = policyOn("2026-11-18");
        assertThrows(IllegalArgumentException.class, () -> p.chargeAmount(null, null));
    }

    @Test
    @DisplayName("Дата реєстрації відсутня, але скасування задано → IllegalArgumentException")
    void registeredNullWithCancellation() {
        TrialPolicy p = policyOn("2026-11-18");
        assertThrows(IllegalArgumentException.class, () -> p.chargeAmount(null, d("2026-11-10")));
    }

    @ParameterizedTest(name = "реєстрація {0} при сьогодні 2026-11-18 → виняток")
    @CsvSource({"2026-11-19", "2026-11-25", "2027-11-18"})
    @DisplayName("Реєстрація в майбутньому → IllegalArgumentException")
    void registeredInFuture(String registered) {
        TrialPolicy p = policyOn("2026-11-18");
        assertThrows(IllegalArgumentException.class, () -> p.chargeAmount(d(registered), null));
    }

    @Test
    @DisplayName("Реєстрація «завтра» за Києвом (за UTC ще сьогодні) → IllegalArgumentException")
    void registeredTomorrowKyivButTodayInUtc() {
        // 22:30 UTC 10.11 = 00:30 за Києвом 11.11; реєстрація 12.11 — майбутнє
        TrialPolicy p = policyAtUtc("2026-11-10T22:30:00Z");
        assertThrows(IllegalArgumentException.class, () -> p.chargeAmount(d("2026-11-12"), null));
    }

    @ParameterizedTest(name = "реєстрація 2026-11-10, скасування {0} → виняток")
    @CsvSource({"2026-11-09", "2026-11-01", "2025-11-10"})
    @DisplayName("Скасування раніше реєстрації → IllegalArgumentException")
    void cancelledBeforeRegistered(String cancelled) {
        TrialPolicy p = policyOn("2026-11-18");
        assertThrows(IllegalArgumentException.class, () -> p.chargeAmount(d("2026-11-10"), d(cancelled)));
    }

    @Test
    @DisplayName("Скасування в день реєстрації — коректно (не «раніше») → 0")
    void cancelledSameDayAsRegisteredIsValid() {
        assertEquals(0, policyOn("2026-11-18").chargeAmount(d("2026-11-10"), d("2026-11-10")));
    }

    // ---------- 6. Незалежність від повторних викликів ----------

    @Test
    @DisplayName("Повторні виклики дають той самий результат (немає прихованого стану)")
    void repeatedCallsAreStable() {
        TrialPolicy p = policyOn("2026-11-20");
        for (int i = 0; i < 3; i++) {
            assertEquals(199, p.chargeAmount(d("2026-11-01"), null));
            assertEquals(0, p.chargeAmount(d("2026-11-01"), d("2026-11-07")));
            assertEquals(0, p.chargeAmount(d("2026-11-18"), null));
        }
    }
}
