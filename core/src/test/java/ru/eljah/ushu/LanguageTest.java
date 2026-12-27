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
                assertEquals("уңлар алга",v.label(14));
                assertEquals(new String[]{"Справа вперёд","right side forward","уңлар алга","пурла могыр ончыко"}[i],v.meaning(14));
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
}
