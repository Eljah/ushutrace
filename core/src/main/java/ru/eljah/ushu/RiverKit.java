package ru.eljah.ushu;

import static ru.eljah.ushu.Crew.Swimwear.*;
import static ru.eljah.ushu.Outfit.*;

/** Personal layers, independent of the boat's uniform and the seat's saved equipment.
 * The hem is measured along the thigh, or up the torso for a two-piece suit. */
enum RiverKit {
    LAYSAN (BIKINI,      SPORT, .19, 0x009c9c,0xaffaeb, 0xffb72d,0xfff5c2),
    BULAT  (BOARD_SHORTS,SPORT, .88, 0x214ea9,0x66e7fa, 0x167fcf,0xbef1ff),
    ANYA   (BIKINI,      FIELD, .26, 0xd62956,0xffe9a8, 0xf35339,0xffe7b5),
    EGOR   (BOARD_SHORTS,WORK,  .80, 0x05a784,0x193e62, 0x21ab79,0xccffcb),
    ILDAR  (BOARD_SHORTS,FIELD, .92, 0xca3336,0xffc04f, 0x7154cd,0xe6d6ff),
    ZILYA  (BIKINI,      WORK,  .23, 0x7038b7,0xffaddb, 0xde418a,0xffd6ed),
    GLEB   (BOARD_SHORTS,WALK,  .84, 0x263b55,0xff8742, 0x079fa8,0xbaffef),
    AIDA   (BIKINI,      WALK,  .28, 0x2056ae,0xfffaf2, 0xc83a43,0xffdac6),
    GULNAZ (BIKINI,      SPORT, .22, 0xf86743,0x72255d, 0x91bf29,0xf5ffca);

    final Crew.Swimwear kind;
    final double hem;
    final Item swim,rain;
    RiverKit(Crew.Swimwear kind,int style,double hem,int colour,int trim,int shell,int tape){
        this.kind=kind;this.hem=hem;
        swim=new Item("Купальный костюм",style,colour,trim,.94,-1,0xff772b);
        rain=new Item("Дождевик",RAIN,shell,tape,1.28);
    }
}
