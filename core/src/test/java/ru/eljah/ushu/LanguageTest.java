package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.voice.Voice;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Set;
import static org.junit.Assert.*;

public class LanguageTest {
    private static String asset(String name) throws Exception{
        return new String(Files.readAllBytes(Paths.get("src/main/resources/assets/"+name)),"UTF-8");
    }
    @Test public void allLanguagesHaveGlyphsAndStableSpeechIds() throws Exception{
        String table=asset("labels.txt");
        Set<Integer> glyphs=new HashSet<>();
        for(String line:asset("type.fnt").split("\n"))if(line.startsWith("char id="))
            glyphs.add(Integer.valueOf(line.substring(8,line.indexOf(' ',8))));
        Language.load(table);
        Voice v=new Voice(null);
        try{
            for(int i=0;i<4;i++){
                Language.select(Language.code(i));
                assertEquals(new String[]{"Вручную","Manual","Кулдан","Кид дене"}[i],Language.t("Вручную"));
                assertEquals(i==1?"Autopilot":"Автопилот",Language.t("Автопилот"));
                assertEquals("уңлар алга",v.label(14));
                assertEquals(new String[]{"Справа вперёд","right side forward","уңлар алга","пурла могыр ончыко"}[i],v.meaning(14));
                assertEquals("барыгыз алга",v.label(16));
                assertEquals("барыгыз табан",v.label(17));
                assertEquals(new String[]{"Все гребцы вперёд","everyone forward","бергә алга","пырля ончыко"}[i],v.meaning(16));
                for(String row:table.split("\n")){
                    if(row.startsWith("#"))continue;
                    String[] values=row.split("\t");
                    String translated=Language.t(values[0]);
                    assertEquals(values[i].trim(),translated.trim());
                    assertFalse(translated.trim().isEmpty());
                    for(char c:translated.toCharArray())assertTrue("Missing glyph "+c,glyphs.contains((int)c));
                }
            }
            Language.select("unknown");
            assertEquals("ru",Language.code());
        }finally{Language.select("ru");}
    }

    @Test public void crewButtonAndRiverTermsUseTheLocalVocabulary() throws Exception{
        Language.load(asset("labels.txt"));
        try{
            Language.select("tt");
            assertEquals("Бергә",Language.t("Все"));
            assertEquals("Тәгәрмән шарлавыгы",Language.t("Порог Мельница"));
            assertEquals("Шарлавыкка",Language.t("К порогу"));
            assertEquals("Шарлавыкта",Language.t("На пороге"));
            Language.select("mhr");
            assertEquals("Пырля",Language.t("Все"));
            assertEquals("Вакш кӱ лондем",Language.t("Порог Мельница"));
            assertEquals("Кӱ лондем деке",Language.t("К порогу"));
            assertEquals("Кӱ лондемыште",Language.t("На пороге"));
            assertEquals("Эҥер мугыр-влак",Language.t("Крутые излучины"));
        }finally{Language.select("ru");}
    }
}
