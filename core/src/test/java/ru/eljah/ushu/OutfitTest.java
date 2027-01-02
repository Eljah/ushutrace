package ru.eljah.ushu;

import com.badlogic.gdx.Preferences;
import java.awt.image.BufferedImage;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.Test;
import static org.junit.Assert.*;

public class OutfitTest {
    private final Map<String,Integer> values=new HashMap<>();
    private final Preferences prefs=(Preferences)Proxy.newProxyInstance(
        Preferences.class.getClassLoader(),new Class<?>[]{Preferences.class},(self,method,args)->{
            if("getInteger".equals(method.getName()))return values.getOrDefault(args[0],(Integer)args[1]);
            if("putInteger".equals(method.getName()))values.put((String)args[0],(Integer)args[1]);
            return self;
        });

    @Test public void previewMatchesWeatherWithoutChangingAnySavedOutfit(){
        assertSame(CrewArt.Layer.DAY,CrewArt.Layer.read(null));
        assertSame(CrewArt.Layer.DAY,CrewArt.Layer.read("unknown"));
        Crew crew=new Crew(prefs);
        for(int id=0;id<Crew.TEAM.length;id++){
            int seat=id%6;
            crew.choose(seat,id);
            Outfit base=crew.outfit(seat);
            Outfit.Item coat=base.jacket,pants=base.pants,boots=base.boots;
            CrewArt.Clothing layer=new CrewArt.Clothing(seat);
            CrewLife life=new CrewLife(id);
            CrewEffort effort=new CrewEffort(id);
            for(String weather:new String[]{"rain","swim"}){
                boolean hot=weather.equals("swim");
                CrewArt.Layer preview=CrewArt.Layer.read(weather);
                Outfit outfit=layer.worn(base,crew.at(seat).gear,preview,false);
                assertEquals(hot?"Купальный костюм":"Дождевик",outfit.jacket.name);
                assertSame(hot?outfit.jacket:pants,outfit.pants);
                assertSame(hot?Outfit.BAREFOOT:boots,outfit.boots);
                assertEquals(hot,outfit.jacket.vest!=0);
                assertEquals(-1,outfit.jacket.torso); // neither uses a jacket atlas with an exposed vest
                Weather sky=hot?Weather.SUN:Weather.RAIN;
                int wait=CrewProfile.durationTicks(30,CrewProfile.of(id).kWeather);
                int change=CrewLife.durationTicks(id,CrewLife.CHANGE,hot);
                for(int i=1;i<wait+change;i++)life.tick(effort,sky,hot,0,true,false);
                assertEquals(CrewLife.CHANGE,life.action());
                assertEquals(1,life.remaining());
                assertNotSame(preview,CrewArt.Layer.current(life));
                life.tick(effort,sky,hot,0,true,false);
                assertSame(preview,CrewArt.Layer.current(life));
                assertSame(base,layer.worn(base,crew.at(seat).gear,CrewArt.Layer.DAY,false));
                assertSame(coat,base.jacket);
                assertSame(pants,base.pants);
                assertSame(boots,base.boots);
            }
        }
        assertTrue(values.isEmpty());
    }

    @Test public void allClothesCanBeReassignedAndRestoredWithoutChangingTheCrew(){
        Crew crew=new Crew(prefs);
        Outfit kit=crew.outfit(0);
        Outfit.Item neighbour=crew.outfit(1).jacket;
        Set<Integer> cuts=new HashSet<>();
        Set<String> combinations=new HashSet<>();
        for(int j=0;j<Outfit.JACKETS.length;j++){
            cuts.add(kit.jacket.style);
            for(int p=0;p<Outfit.PANTS.length;p++){
                for(int b=0;b<Outfit.BOOTS.length;b++){
                    String name=kit.jacket.name+" "+kit.pants.name+" "+kit.boots.name;
                    assertTrue(name,combinations.add(name));
                    crew.save();
                    Outfit loaded=new Crew(prefs).outfit(0);
                    assertSame(kit.jacket,loaded.jacket);
                    assertSame(kit.pants,loaded.pants);
                    assertSame(kit.boots,loaded.boots);
                    kit.cycleBoots();
                }
                kit.cyclePants();
            }
            kit.cycleJacket();
        }
        assertEquals(4,cuts.size());
        assertEquals(72,combinations.size());
        assertSame(neighbour,crew.outfit(1).jacket);
        assertArrayEquals(new int[]{0,1,2,3,4,5},crew.seats);
        for(int hero=0;hero<Crew.TEAM.length;hero++){
            crew.choose(0,hero);
            assertSame(Crew.TEAM[hero],crew.at(0));
            assertSame(kit,crew.outfit(0));
        }
    }

    @Test public void invalidSavedPartRestoresJustThatSlot(){
        Crew crew=new Crew(prefs);
        Outfit kit=crew.outfit(3);
        kit.cyclePants();
        kit.cycleBoots();
        crew.save();
        values.put("jacket3",Integer.MAX_VALUE);
        Outfit loaded=new Crew(prefs).outfit(3);
        assertSame(kit.jacket,loaded.jacket);
        assertSame(kit.pants,loaded.pants);
        assertSame(kit.boots,loaded.boots);
    }

    @Test public void eachFootAndShaftHasFiveSeparateTransparentTurnaroundViews() throws Exception{
        check("footwear.png",LegArt.FEET,Outfit.BOOTS.length);
        check("gaiters.png",LegArt.SHAFTS,3);
        check("laysan-legs.png",LegArt.PARTS,2);
    }

    private static void check(String file,int[][] parts,int rows)throws Exception{
        BufferedImage sheet=ImageIO.read(OutfitTest.class.getResource("/assets/"+file));
        assertEquals(rows*5,parts.length);
        assertTrue(sheet.getColorModel().hasAlpha());
        for(int i=0;i<parts.length;i++){
            int[] box=parts[i];
            BufferedImage image=sheet.getSubimage(box[0],box[1],box[2],box[3]);
            int solid=0;
            for(int x=0;x<box[2];x+=3)for(int y=0;y<box[3];y+=3){
                if((image.getRGB(x,y)>>>24)>190)solid++;
            }
            String key=file+" piece "+i;
            assertTrue(key,solid>box[2]*box[3]/34);
            assertTrue(key,(image.getRGB(0,0)>>>24)<32);
            assertTrue(key,(image.getRGB(box[2]/2,box[3]/2)>>>24)>200);
            if(i%5!=0)assertTrue(key,box[0]>parts[i-1][0]+parts[i-1][2]);
        }
    }
}
