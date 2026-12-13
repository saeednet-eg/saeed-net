package com.saeed.monabbeh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.TimeZone;

/** The sentences he would actually say, parsed into alarms. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = MonabbehApp.class)
public class VoiceTest {

    private static VoiceCommand p(String text) {
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Cairo"));
        return VoiceCommand.parse(text);
    }

    private static void at(String text, int hour, int minute) {
        VoiceCommand v = p(text);
        assertTrue(text + " should be understood (" + v.error + ")", v.ok);
        assertEquals(text + " hour", hour, v.hour);
        assertEquals(text + " minute", minute, v.minute);
    }

    @Test
    public void thePhrasesHeWouldSay() {
        at("صحّيني الساعة ستة ونص الصبح", 6, 30);
        at("صحيني الساعة ستة والنص الصبح", 6, 30);
        at("منبه ٧:٣٠", 7, 30);
        at("منبه 7:30", 7, 30);
        at("صحيني 6:45", 6, 45);
        at("عايز منبه على خمسة الفجر", 5, 0);
        at("بكرة تمانية بالليل", 20, 0);
        at("منبه عشرة إلا ربع بالليل", 21, 45);
        at("تلاتة العصر", 15, 0);
        at("اتنين ونص بعد الضهر", 14, 30);
        at("حداشر الصبح", 11, 0);
        at("اتناشر الضهر", 12, 0);
        at("سبعة وربع الصبح", 7, 15);
        at("٩ بالليل", 21, 0);
    }

    @Test
    public void repetitionAndDays() {
        VoiceCommand every = p("كل يوم خمسة الفجر");
        assertTrue(every.ok);
        assertEquals(0x7F, every.repeat);

        VoiceCommand work = p("أيام الشغل سبعة الصبح");
        assertTrue(work.ok);
        assertTrue("Sunday is in the work week", (work.repeat & Alarm.maskFor(1)) != 0);
        assertTrue("Thursday is in the work week", (work.repeat & Alarm.maskFor(5)) != 0);
        assertFalse("Friday is not", (work.repeat & Alarm.maskFor(6)) != 0);

        VoiceCommand friday = p("الجمعة تسعة الصبح");
        assertTrue(friday.ok);
        assertEquals(Alarm.maskFor(6), friday.repeat);

        VoiceCommand once = p("بكرة تمانية بالليل");
        assertTrue(once.tomorrow);
        assertEquals(0, once.repeat);
    }

    @Test
    public void aSentenceWithoutATimeSaysSoInsteadOfGuessing() {
        VoiceCommand v = p("عايز أنام");
        assertFalse(v.ok);
        assertTrue(v.error.contains("الساعة"));
        VoiceCommand empty = p("");
        assertFalse(empty.ok);
        assertTrue(empty.error.length() > 0);
    }

    @Test
    public void theAlarmItBuildsIsARealOne() {
        VoiceCommand v = p("صحيني 6:30 الصبح");
        Alarm a = v.toAlarm();
        assertEquals(6, a.hour);
        assertEquals(30, a.minute);
        assertTrue(a.enabled);
        long next = v.when();
        assertTrue("it has to be in the future", next > System.currentTimeMillis());
        assertTrue(v.summary().contains("6:30"));
    }

    @Test
    public void theSummaryNamesTheRepetition() {
        assertTrue(p("كل يوم 5 الصبح").summary().contains("كل يوم"));
        assertTrue(p("الجمعة 9 الصبح").summary().contains("الجمعة"));
        assertTrue(p("بكرة 8 بالليل").summary().contains("بكرة"));
    }
}
