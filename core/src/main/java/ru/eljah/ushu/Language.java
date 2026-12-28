package ru.eljah.ushu;

import java.util.HashMap;
import java.util.Map;

/** UI only. Never translate IDs, voice template keys, saved records or simulation input. */
public final class Language {
    private static final String[] CODES={"ru","en","tt","mhr"};
    // Column order in labels.txt is independent of the order in the UI.
    static final String[] NAMES={"Русский","English","Татарча","Марий"};
    private static final int[] MENU={3,2,0,1};
    private static final Map<String,String[]> labels=new HashMap<>();
    private static int current;

    private Language(){}
    static void load(String table){
        labels.clear();
        for(String row:table.split("\n")){
            if(row.trim().isEmpty()||row.startsWith("#"))continue;
            String[] cells=row.split("\t");
            if(cells.length!=CODES.length)throw new IllegalArgumentException("Invalid translation row "+row);
            String key=cells[0],plain=key.trim();
            int left=key.indexOf(plain);
            for(int i=1;i<cells.length;i++)
                cells[i]=key.substring(0,left)+cells[i].trim()+key.substring(left+plain.length());
            if(labels.put(key,cells)!=null)throw new IllegalArgumentException("Duplicate label "+key);
        }
    }
    static void select(String code){
        current=0;
        if("chm".equals(code)||"mar".equals(code))code="mhr";
        for(int i=0;i<CODES.length;i++)if(CODES[i].equals(code))current=i;
    }
    static int index(){return current;}
    static int menuLanguage(int slot){return MENU[slot];}
    static String code(){return CODES[current];}
    static String code(int i){return CODES[i];}
    static String decimal(){return current==1?".":",";}

    /** Command templates are indexed by their original Tatar pronunciation. */
    public static String spokenName(String key){
        String[] row=labels.get(key);
        return row==null?key:row[2];
    }

    public static String t(String original){
        String[] row=labels.get(original);
        return row==null?original:row[current];
    }
}
