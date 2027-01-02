package ru.eljah.ushu;

import org.junit.Test;
import ru.eljah.ushu.voice.Voice;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Set;
import static org.junit.Assert.*;

public class LanguageTest {
    @Test public void menuUsesSelfNamesInDisplayOrderWithoutReorderingTranslations(){
        String[] codes={"mhr","tt","ru","en"},names={"Марий","Татарча","Русский","English"};
        assertEquals(codes.length,Language.NAMES.length);
        for(int slot=0;slot<codes.length;slot++){
            int id=Language.menuLanguage(slot);
            assertEquals(codes[slot],Language.code(id));
            assertEquals(names[slot],Language.NAMES[id]);
        }
    }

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
                assertEquals("уңнар алга",v.label(14));
                assertEquals(new String[]{"Справа вперёд","right side forward","уңнар алга","пурла могыр ончыко"}[i],v.meaning(14));
                assertEquals("барыгыз алга",v.label(16));
                assertEquals("барыгыз табан",v.label(17));
                assertEquals("барыгыз артка",v.label(Voice.REVERSE+8));
                assertEquals("суллар руль",v.label(Voice.RUDDER));
                assertEquals("уңнар руль",v.label(Voice.RUDDER+1));
                assertEquals("руль",v.label(Voice.RUDDER+2));
                assertEquals("тарак",v.label(Voice.DUCK));
                assertEquals(new String[]{"Расчёска!","Duck!","Тарак!","Кумылза!"}[i],v.meaning(Voice.DUCK));
                assertNotEquals(v.meaning(17),v.meaning(Voice.REVERSE+8));
                assertNotEquals(Language.t("Табан"),Language.t("Гребок назад"));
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

    @Test public void namesUseTheLocalAlphabetWhileVoiceKeysStayInTatar() throws Exception{
        Language.load(asset("labels.txt"));
        Voice v=new Voice(null);
        String[] names={"Лейсан","Булат","Аня","Егор","Ильдар","Зиля","Глеб","Аида","Гульназ"};
        String[] tatar={"Ләйсән","Булат","Аня","Егор","Илдар","Зилә","Глеб","Аида","Гөлназ"};
        String[] latin={"Läysän","Bulat","Anya","Yegor","İldar","Zilä","Gleb","Aida","Gölnaz"};
        try{
            for(String code:new String[]{"ru","tt","en","mhr","ru"}){
                Language.select(code);
                for(int i=0;i<names.length;i++){
                    String name=Crew.TEAM[i].name;
                    String expected=code.equals("tt")?tatar[i]:code.equals("en")?latin[i]:names[i];
                    assertEquals(expected,Language.t(name));
                    v.setNames(new String[]{name,"2","3","4","5","6"});
                    assertEquals(tatar[i]+" алга",v.label(0));
                    assertEquals(expected+" алга",v.displayPhrase(0));
                    assertTrue(v.meaning(0).startsWith(expected+" "));
                }
            }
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
