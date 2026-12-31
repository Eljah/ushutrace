package ru.eljah.ushu;

import static ru.eljah.ushu.Language.t;

import com.badlogic.gdx.*;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.utils.TimeUtils;
import ru.eljah.ushu.sim.Boat;
import ru.eljah.ushu.sim.StrokeLimits;
import ru.eljah.ushu.sim.Flow;
import ru.eljah.ushu.sim.GeoRiver;
import ru.eljah.ushu.sim.River;
import ru.eljah.ushu.voice.Headset;
import ru.eljah.ushu.voice.Microphone;
import ru.eljah.ushu.voice.Voice;
import ru.eljah.ushu.voice.PhraseEngine;
import static ru.eljah.ushu.Paint.*;
import static com.badlogic.gdx.Input.Keys.*;

/** All screens share the same controls on touch devices, mouse and keyboard. */
public final class UshuGame extends ApplicationAdapter {
    private enum Page { TITLE, CREW, HELP, VOICE, RUN, PAUSE, FINISH, ORBIT, STUDY, PLAN, LOG, SCOUT, REPORT, KIT, DIARY, FLEET }
    private Page page=Page.TITLE,back=Page.TITLE;
    private final Microphone mic;
    private final Pilot pilot=new Pilot();
    private final StrokeGesture[] touch=new StrokeGesture[10];
    private final float[][] bounds=new float[48][4];
    private final int[] actions=new int[48];
    private int buttons,seat,phrase=14;
    private String heard="";
    private int heardTarget;
    private float w,h;
    private double now,fade,record,accumulator;
    private int lastContacts;
    private boolean demo,assisted;
    private Paint p;
    private Crew crew;
    private static final int MULTI=-300, HEAT=-320, BOTS=-340, EFFORT=-341;
    private final FleetSetup setup=new FleetSetup();
    private int heat=-1;
    private boolean fleetMenuOnLoad,showTraits;
    private String initialOpponents,initialLineup;
    private final CrewHud crewPanel=new CrewHud();
    private static final int DRIFT=-342,SHORE=-343,REPORT_CREW=-344,TRAITS=-345;
    private static final int LINEUP=-356,SPRINT=-357;
    private int sprintFinger=-1,sprintMask,sprintTick;
    public void lineups(String choice){initialLineup=choice;}
    public void opponents(String count){initialOpponents=count;}
    private Race race,local,finalCamp,bends,floodRace;
    private static final int TOUR=-350,LOAD=-351,DUCK=-352,BOARD=-353,JOIN=-354,SCORE=-355;
    private static final int TOUR_MODE=99;
    private final FleetBoard board=new FleetBoard();
    private boolean showBoard,boardVoice,saveError;
    private int savedAt,lastNight;
    private double netTime,lastPaint,drawAfter;
    public interface Sockets {OnlineMatch.Socket create(String address);}
    private Sockets sockets;
    private OnlineMatch.Socket socket;
    private OnlineMatch online;
    private String endpoint,room;
    public UshuGame network(Sockets sockets,String endpoint,String room){
        this.sockets=sockets;
        this.endpoint=endpoint;
        this.room=room==null?"ushut":room;
        return this;
    }
    private Crew viewing(){return race.fleet==null?crew:race.fleet.crews[race.slot];}
    private byte[] mapData,iletData,driftData;
    private String inventory;
    private boolean assistedAtCamp,demoAtCamp;
    private final StageBrief brief=new StageBrief();
    private final MillReport report=new MillReport();
    private RiverView view;
    private Voice voice;
    private PhraseEngine phraseEngine;
    private boolean voiceOnLoad;
    private static final int SIDE_VOICE = -238, TEAM_VOICE = -239, OWN_VOICE = -240, HEADSET = -241;
    private Headset headset;

    public UshuGame phrases(PhraseEngine engine){
        this.phraseEngine=engine;
        return this;
    }

    private Sounds sounds;
    private boolean audible,audioUnlocked;
    private Preferences prefs;
    static final int PLAY=1,EDIT=2,HELP=3,MIC=4,DEMO=5,RETURN=6,RESUME=7,RESET=8,RESCUE=9,
        ZOOM=10,PAUSE=11,RECORD=12,CLEAR=13,LISTEN=14,HOME=15,TAKE=16,TEST=17,AUDIO=18,ATLAS=19,
        CLIMATE=20,INSPECT=21,SPIN=22,MOVE=23,REVERSE=24,STEP=25,FIRST_SKY=26;
    private final Fitting fitting=new Fitting();
    private static final int DAY_KIT=-364,RAIN_KIT=-365,SWIM_KIT=-366;
    private CrewArt.Layer initialLayer=CrewArt.Layer.DAY;
    public void previewOutfit(String name){initialLayer=CrewArt.Layer.read(name);}
    private boolean kitOnLoad,nearLog,directLaunch,waiting;
    private static final int CAST_OFF=-232,RUDDER_PORT=-233,RUDDER_STARBOARD=-234;
    private final Comparison study=new Comparison();
    private boolean compareOnLoad,planOnLoad,practiceOnLoad,localOnLoad,bendsOnLoad,floodOnLoad,sketchOnLoad,tripVoice;
    private static final int LOCAL=-66,TRAIN=-67,BENDS=-68,FLOOD=-69;
    private final TripPanel panel=new TripPanel();
    private int[] savedSeats;
    private static final int STYLE=-13;
    private int turnFinger=-1;
    private double turnX,angle,rehearsal;
    private boolean spinning,reverse,still;

    private final double requested;
    private final String sky;
    private final boolean inspect;
    private String recordKey;
    public interface Profile extends Logbook.Store {
        boolean ready();
        boolean signedIn();
        void show();
    }
    private Profile profile;
    private Logbook.History history;
    private int historyStart;
    private static final int OLDER=-246,NEWER=-247,HISTORY_ROWS=7;
    public UshuGame history(Logbook.History value){history=value;return this;}
    private Logbook logbook;
    private boolean guided;
    private static final int PROFILE=-244,CONTINUE_ROUTE=-245;
    public void profile(Profile value){profile=value;}

    private boolean riverOnLoad;
    private double from;
    private AtlasLaunch atlas;
    public void atlasLaunch(String at,String j){atlas=AtlasLaunch.parse(at,j);}
    public UshuGame riverOffset(String metres){
        if(metres!=null)try{
            double value=Double.parseDouble(metres);
            if(value>0&&value<150000)from=value;
        }catch(NumberFormatException ignored){ /* normal launch */ }
        return this;
    }
    public UshuGame(Microphone microphone){this(microphone,GeoRiver.START);}
    public UshuGame(Microphone microphone,double station){this(microphone,station,null);}
    public UshuGame(Microphone microphone,double station,String weather){
        this(microphone,station,weather,false);
    }
    public UshuGame(Microphone microphone,double station,String weather,boolean inspect){
        mic=microphone;requested=station;sky=weather;this.inspect=inspect;
    }

    public UshuGame compareAt(String degrees,String phase,String move,String mode,String zoom,String side){
        return compareAt(degrees,phase,move,mode,zoom,side,null);
    }
    public UshuGame compareAt(String degrees,String phase,String move,String mode,String zoom,String side,String seconds){
        compareOnLoad=true;
        study.configure(degrees,phase,move,mode,zoom,side,seconds);
        return this;
    }
    public UshuGame openView(String pageName,String mode,String hero){
        return openView(pageName,mode,hero,null);
    }
    public UshuGame openView(String pageName,String mode,String hero,String bend){
        if("fleet".equals(pageName)){
            // A bare fleet link opens the local setup. Keep the default network room.
            heat="tour".equals(mode)?TOUR_MODE:endpoint!=null&&!"setup".equals(mode)?Fleet.JAM:-1;
            for(int i=0;i<Fleet.KEYS.length;i++)if(Fleet.KEYS[i].equals(mode))heat=i;
            fleetMenuOnLoad=heat<0;
        }
        riverOnLoad="river".equals(pageName);
        voiceOnLoad="voice".equals(pageName);
        kitOnLoad="kit".equals(pageName);
        planOnLoad="trip".equals(pageName);
        practiceOnLoad="mill".equals(pageName);
        localOnLoad="local".equals(pageName);
        nearLog="logs".equals(pageName);
        bendsOnLoad=nearLog||"bends".equals(pageName);
        directLaunch=nearLog||bendsOnLoad&&"play".equals(mode);
        brief.bendIndex=bendsOnLoad?BendCourse.index(bend):0;
        floodOnLoad="flood".equals(pageName);
        sketchOnLoad="game".equals(mode);
        study.selectHero(hero);
        return this;
    }
    private String initialLanguage;
    public interface LanguageListener { void selected(String code); }
    private LanguageListener listener;
    public UshuGame language(String code,LanguageListener onChange){
        initialLanguage=code;
        listener=onChange;
        return this;
    }

    // The web album can change language before create() or over a live game.
    // Don't echo a launcher selection back to the browser listener.
    public void launcherLanguage(String code){
        initialLanguage=code;
        if(prefs==null)return;
        Language.select(code);
        prefs.putString("language",Language.code()).flush();
        heard="";
        buttons=0;
    }

    @Override public void create(){
        prefs=Gdx.app.getPreferences("UshutRace1");
        setup.init(prefs,heat<0,initialOpponents,initialLineup);
        Language.load(Gdx.files.internal("assets/labels.txt").readString("UTF-8"));
        Language.select(initialLanguage==null?prefs.getString("language","ru"):initialLanguage);
        if(profile!=null&&!profile.ready())profile=null;
        logbook=new Logbook(profile!=null?profile:Logbook.local(prefs,history));
        crew=new Crew(prefs);
        voice=new Voice(mic);
        voice.useEngine(phraseEngine,prefs.getInteger("voiceMode",6));
        voice.setNames(crew.names());
        voice.preload();
        for(int i=0;i<touch.length;i++) touch[i]=new StrokeGesture();
        p=new Paint();
        sounds=new Sounds();
        audible=prefs.getBoolean("audio",true);
        audioUnlocked=Gdx.app.getType()!=Application.ApplicationType.WebGL;
        headset=new Headset(prefs.getInteger("headsetMode",Headset.AUTO));
        mapData=Gdx.files.internal("assets/yushut.bin").readBytes();
        inventory=Gdx.files.internal("assets/wood.json").readString("UTF-8");
        iletData=Gdx.files.internal("assets/ilet.bin").readBytes();
        driftData=Gdx.files.internal("assets/ilet-drift.bin").readBytes();
        if(!riverOnLoad)atlas=null;
        race=local=Race.journey(mapData,iletData,atlas==null?requested:atlas.origin(),inventory,driftData);
        recordKey="ilet-a295-"+GeoRiver.EPOCH+"-"+(int)race.river.origin();
        // Survey only the visible reach, even when entering via a deep link.
        if(bendsOnLoad)race=bendCourse();
        else if(floodOnLoad)race=floodCourse();
        view=new RiverView(p,race,crew);
        view.raft.preview=initialLayer;
        view.weather=Weather.read(sky,Weather.read(prefs.getString("weather","sun"),Weather.SUN));
        resize(Gdx.graphics.getWidth(),Gdx.graphics.getHeight());
        Gdx.input.setCatchKey(BACK,true);
        Gdx.input.setInputProcessor(new InputAdapter(){
            @Override public boolean keyUp(int key){
                if(key==LEFT||key==RIGHT)turnKeys.release();
                return false;
            }
            @Override public boolean keyDown(int key){
                audioUnlocked=true;
                if(languageOpen&&(key==ESCAPE||key==BACK)){
                    languageOpen=false;
                    buttons=0;
                    return true;
                }
                if(showBoard&&(key==ESCAPE||key==BACK||key==TAB||key==P)){act(BOARD);return true;}
                if(showBoard)return true;
                if(page==Page.RUN&&race.fleet!=null){
                    if(key==TAB){act(BOARD);return true;}
                    if(key==X&&showEffort()){act(DUCK);return true;}
                    if(showEffort()&&key==I){act(REPORT_CREW);return true;}
                    if(showEffort()&&(key==ESCAPE||key==BACK)&&crewPanel.detail()){
                        act(CrewHud.LIST);return true;
                    }
                }
                if(key==P&&page!=Page.LOG&&page!=Page.RUN&&page!=Page.PAUSE)return true;
                if(key==ESCAPE||key==BACK||key==P){
                    if(page==Page.SCOUT||page==Page.REPORT)act(HOME);
                    else if(page==Page.LOG||page==Page.PLAN)act(TripPanel.CLOSE);
                    else if(page==Page.RUN) act(PAUSE);
                    else if(page==Page.PAUSE) act(RESUME);
                    else if(page!=Page.TITLE) act(RETURN);
                    return true;
                }
                if(page==Page.DIARY&&(key==LEFT||key==RIGHT)){act(key==LEFT?NEWER:OLDER);return true;}
                if(key==C&&(page==Page.ORBIT||page==Page.STUDY||page==Page.KIT)){
                    act(view.raft.preview==CrewArt.Layer.DAY?RAIN_KIT:view.raft.preview==CrewArt.Layer.RAIN?SWIM_KIT:DAY_KIT);
                    return true;
                }
                if(page==Page.STUDY){study.key(key,view);return true;}
                if(key==H&&(page==Page.RUN||page==Page.VOICE)){act(HEADSET);return true;}
                if(page==Page.RUN&&waiting&&key!=Z&&key!=B&&key!=C&&key!=M&&key!=SHIFT_LEFT&&key!=SHIFT_RIGHT){
                    if(key==W||key==SPACE||key==UP)act(CAST_OFF);
                    else waiting=false;
                }
                if(key==B&&(page==Page.ORBIT||page==Page.RUN)){act(STYLE);return true;}
                if(page==Page.SCOUT&&race==floodRace&&(key==LEFT||key==RIGHT)){
                    brief.flood.select(key==LEFT?FloodPanel.PREV:FloodPanel.NEXT);
                    return true;
                }
                if(key==ENTER){
                    if(page==Page.SCOUT)act(StageBrief.CREW);
                    else if(page==Page.REPORT)act(MillReport.RETRY);
                    else if(page==Page.PLAN)act(TripPanel.GO);
                    else if(page==Page.LOG)act(TripPanel.CLOSE);
                    else if(page==Page.TITLE||page==Page.CREW||page==Page.FINISH) act(PLAY);
                    else if(page==Page.PAUSE) act(RESUME);
                    else if(page==Page.RUN) act(TAKE);
                    return true;
                }
                if(key==C&&(page==Page.RUN||page==Page.TITLE)){act(CLIMATE);return true;}
                if(page==Page.ORBIT||page==Page.KIT){
                    if(key==SPACE)act(STEP);
                    if(key==LEFT||key==RIGHT)spinning=false;
                    return true;
                }
                if(page==Page.RUN){
                    if(key==TAB&&race.trip.active){act(TripPanel.LOG);return true;}
                    if(key==Z)act(ZOOM);
                    if(key==M)act(LISTEN);
                    if(key==R)act(RESCUE);
                    if(key>=NUM_1&&key<=NUM_6){
                        takeOver(); race.command(key-NUM_1,held(SHIFT_LEFT)||held(SHIFT_RIGHT));
                    }
                }
                return false;
            }
            @Override public boolean touchDown(int sx,int sy,int finger,int button){
                audioUnlocked=true;
                if(finger>=touch.length) return false;
                return press(screenX(sx),screenY(sy),finger);
            }
            @Override public boolean touchDragged(int sx,int sy,int finger){
                if(page==Page.STUDY){study.drag(screenX(sx),finger,w);return true;}
                if((page==Page.ORBIT||page==Page.KIT)&&turnFinger==finger){
                    double x=screenX(sx);
                    angle+=(x-turnX)*Math.PI*2/w;turnX=x;
                    return true;
                }
                if(finger<touch.length&&touch[finger].target!=-1) touch[finger].add(screenX(sx),screenY(sy));
                return true;
            }
            @Override public boolean touchUp(int sx,int sy,int finger,int button){
                if(finger==sprintFinger)sprintFinger=-1;
                if(page==Page.STUDY)study.release(finger);
                if(turnFinger==finger)turnFinger=-1;
                if(finger<touch.length&&page==Page.RUN&&touch[finger].target!=-1){
                    touch[finger].add(screenX(sx),screenY(sy));
                    touch[finger].release(race,clock());
                }
                return true;
            }
            @Override public boolean touchCancelled(int x,int y,int finger,int button) {
                if(finger==sprintFinger)sprintFinger=-1;
                study.release(finger);
                if(finger<touch.length) touch[finger].target=-1;
                return true;
            }
        });
        view.raft.drawn=!sketchOnLoad;
        if(heat>=0){
            if(endpoint!=null&&sockets!=null)connect(heat);
            else raceFleet(heat);
        }
        else if(fleetMenuOnLoad)act(MULTI);
        else if(riverOnLoad){
            start(false);
            waiting=true;
        }else if(voiceOnLoad)act(MIC);
        else if(kitOnLoad)act(Fitting.OPEN);
        else if(planOnLoad)act(TripPanel.PLAN);
        else if(practiceOnLoad)act(TRAIN);
        else if(localOnLoad)act(LOCAL);
        else if(bendsOnLoad){
            act(BENDS);
            if(directLaunch){
                start(false);
                // Do not drift past the scene while WebGL loads in a background tab.
                waiting=true;
            }
        }
        else if(floodOnLoad)act(FLOOD);
        else if(compareOnLoad)act(Comparison.OPEN);
        else if(inspect)act(INSPECT);
    }

    @Override public void resize(int width,int height){
        float scale=Math.min(Math.max(1,width)/1080f,Math.max(1,height)/720f);
        w=Math.max(1,width)/scale;
        h=Math.max(1,height)/scale;
        buttons=0;
    }
    private float screenX(int sx){ return sx*w/Math.max(1,Gdx.graphics.getWidth()); }
    private float screenY(int sy){ return h-sy*h/Math.max(1,Gdx.graphics.getHeight()); }
    private static double clock(){ return TimeUtils.millis()*.001; }
    private static boolean held(int key){ return Gdx.input.isKeyPressed(key); }
    private void to(Page next){
        turnKeys.release();
        sprintFinger=-1;
        languageOpen=showBoard=boardVoice=false;
        if(page==Page.RUN&&(next==Page.PAUSE||next==Page.FINISH||next==Page.HELP||next==Page.VOICE))saveRace();
        if(next==Page.TITLE){
            closeConnection();
            voice.setNames(crew.names());
            brief.bendIndex=0;nearLog=waiting=false;
            from=0;riverOnLoad=false;
            if(atlas!=null){
                atlas=null;
                if(local.river.origin()!=GeoRiver.START){
                    local=Race.journey(mapData,iletData,GeoRiver.START,inventory,driftData);
                    recordKey="ilet-a295-"+GeoRiver.EPOCH+"-"+GeoRiver.START;
                }
            }
            tripVoice=false;
            finalCamp=null;
            back=Page.TITLE;
            use(local);
        }
        if(next==Page.TITLE&&savedSeats!=null){
            System.arraycopy(savedSeats,0,crew.seats,0,crew.seats.length);
            savedSeats=null;voice.setNames(crew.names());
        }
        if(page==Page.STUDY)study.leave(view,crew);
        if(page==Page.KIT){
            turnFinger=-1;
            view.raft.leaveStudy();
            crew.configure(race.boat);view.reset();
        }
        if(page==Page.RUN||page==Page.VOICE) voice.stop();
        if(page==Page.RUN) sounds.stop();
        if(page==Page.CREW){ crew.save(); voice.setNames(crew.names()); }
        buttons=0;
        for(StrokeGesture g:touch) g.target=-1;
        page=next;
    }
    private String floodData(int mode){
        return mode==Fleet.JAM?Gdx.files.internal("assets/flood.json").readString("UTF-8"):null;
    }
    private void raceFleet(int mode){
        closeConnection();
        boolean tour=mode==TOUR_MODE;
        if(tour)mode=Fleet.RIVER;
        Fleet match=FleetSave.local(mode,setup.bots,crew,mapData,iletData,inventory,driftData,floodData(mode),
                tour||setup.effort,view.weather,(int)TimeUtils.millis(),setup.equal(),prefs);
        if(tour)match.startTour();
        if(page==Page.FLEET)setup.save(prefs);
        beginMatch(match,false,true);
    }
    private void beginMatch(Fleet match,boolean auto,boolean atStart){
        back=Page.TITLE;
        showBoard=saveError=false;
        crewPanel.reset();
        use(match.races[0]);
        savedAt=match.tick;
        lastNight=match.day[0];
        tripVoice=false;
        demo=guided=assisted=auto;
        accumulator=netTime=lastPaint=drawAfter=0;
        to(Page.RUN);
        waiting=atStart;
        voice.setNames(viewing().names());
        view.weather=match.sky.weather();
        view.reset();
    }
    private void saveRace(){
        Fleet f=race.fleet;
        if(f==null||!f.withEffort||online!=null||f.tick==0)return;
        try{
            FleetSave.saveCareers(f,prefs);
            if(f.tour!=null){
                String text=FleetSave.encode(f,demo);
                prefs.putString(FleetSave.KEY,text);
            }
            prefs.flush();
            savedAt=f.tick;saveError=false;
        }catch(RuntimeException failure){saveError=true;}
    }
    private void loadRace(){
        try{
            FleetSave.Saved saved=new FleetSave.Saved(prefs.getString(FleetSave.KEY,""),new Crew(prefs),
                    mapData,iletData,inventory,driftData);
            setup.copy(saved.fleet);
            beginMatch(saved.fleet,saved.automatic,false);
            if(race.done)to(Page.FINISH);
        }catch(RuntimeException bad){saveError=true;}
    }
    private void closeConnection(){
        if(socket!=null)socket.close();
        socket=null; online=null;
    }
    private void connect(int mode){
        closeConnection();
        boolean tour=mode==TOUR_MODE;
        if(tour)mode=Fleet.RIVER;
        Fleet match=new Fleet(mode,setup.bots,new Crew(0),mapData,iletData,inventory,driftData,floodData(mode),true);
        if(tour)match.startTour();
        beginMatch(match,false,false);
        try{
            if(endpoint==null||!(endpoint.startsWith("wss://")||endpoint.startsWith("ws://")))throw new IllegalArgumentException();
            socket=sockets.create(endpoint);
            online=match.online=new OnlineMatch(match,room,socket);
            if(online.error==null)socket.open(online);
        }catch(RuntimeException bad){
            closeConnection();
            online=match.online=new OnlineMatch(match,"",data->{});
            online.error="address";
        }
    }
    private void join(){
        String example="wss://host/match#ushut";
        Gdx.input.getTextInput(new Input.TextInputListener(){
            public void input(String value){
                int hash=value.lastIndexOf('#');
                room=hash<0?"ushut":value.substring(hash+1).trim();
                endpoint=(hash<0?value:value.substring(0,hash)).trim();
                if(page==Page.FLEET)connect(Fleet.JAM);
            }
            public void canceled(){}
        },t("Сервер и комната"),endpoint==null?"":endpoint+"#"+room,example);
    }
    private void syncNetwork(double dt){
        netTime+=dt;
        while(netTime>=1./60){
            netTime-=1./60;
            online.tick();
        }
        if(online.slot>=0&&online.slot!=race.slot){
            Fleet f=online.fleet;
            f.viewer=online.slot;
            use(f.races[f.viewer]);
            voice.setNames(viewing().names());
            view.reset();
        }
        if(online.ready()){
            demo=online.automatic();
            view.weather=online.fleet.sky.weather();
            if(race.done&&page==Page.RUN)to(Page.FINISH);
        }
    }
    private void start(boolean automatic){
        tripVoice=false;
        accumulator=0;
        to(Page.RUN);
        waiting=false;
        if(race==bends)race.startAtBend(crew,brief.bendIndex,nearLog);
        else if(race.journey()&&atlas!=null)race.startFromAtlas(crew,atlas);
        else if(race.journey())race.startAt(crew,riverOnLoad?from:0);
        else race.start(crew);
        demo=automatic;
        assisted=automatic||race.partial();
        guided=automatic;
        logbook.depart(race,automatic,false);
        lastContacts=0;
        view.reset();
    }
    private Race bendCourse(){
        if(bends==null)bends=new Race(new GeoRiver(mapData,BendCourse.ORIGIN),inventory);
        return bends;
    }
    private Race floodCourse(){
        if(floodRace==null)floodRace=Race.flood(mapData,inventory,
                Gdx.files.internal("assets/flood.json").readString("UTF-8"));
        return floodRace;
    }
    private void use(Race next){
        race=next;
        view.use(next);
        lastContacts=0;
    }
    private void plan(int stage){
        if(savedSeats==null){
            savedSeats=new int[crew.seats.length];
            System.arraycopy(crew.seats,0,savedSeats,0,crew.seats.length);
        }
        finalCamp=null;
        guided=demoAtCamp=assistedAtCamp=demo=assisted=tripVoice=false;
        if(stage==0){
            use(new Race(new GeoRiver(mapData,local.river.origin()),inventory));
        }else use(Race.course(mapData,inventory,stage,null));
        landing();
    }
    private void landing(){
        race.trip.preview(crew);
        panel.chooseSeat(crew,0);
        for(int i=0;i<6;i++)if(race.trip.out(crew.seats[i]))panel.chooseSeat(crew,i);
        voice.setNames(crew.names());
        to(race.stage==0?Page.PLAN:Page.SCOUT);
    }
    private void retryMill(){
        tripVoice=false;
        assisted=assistedAtCamp;
        demo=demoAtCamp;
        use(Race.course(mapData,inventory,4,finalCamp));
        landing();
    }
    private void sail(boolean guided){
        accumulator=0;
        if(!race.trip.camp) demo=false;
        this.guided|=guided;
        demo|=guided;
        assisted|=demo||race.practice;
        if(race.stage!=0)race.depart(crew);
        else if(race.trip.camp)race.resumeTrip(crew);
        else race.startTrip(crew);
        lastContacts=race.boat.contacts;
        waiting=race.atPutIn()&&race.time==0&&!demo;
        if(race.time==0)view.raft.drawn=true;
        view.reset();
        voice.setNames(crew.names());
        to(Page.RUN);
        if(tripVoice&&voice.available())voice.listen();
        tripVoice=false;
    }
    private boolean castingOff(){return race.fleet!=null&&race.fleet.castingOff;}
    private void takeOver(){
        if(castingOff())race.fleet.takeHelm();
        switchHelm(false);
    }
    private void switchHelm(boolean automatic){
        if(demo==automatic||!(page==Page.RUN||page==Page.PAUSE))return;
        if(online!=null)online.order(OnlineWire.AUTO,automatic?1:0,null,null,0,0);
        demo=automatic;
        guided|=automatic;
        assisted|=automatic;
        for(StrokeGesture gesture:touch)gesture.target=-1;
        race.trip.cancelPending();
        if(!automatic)race.say("Теперь ты за рулём");
    }
    private static final int LANGUAGE=-210,AUTOPILOT=-211,LANGUAGE_MENU=-212;
    private boolean languageOpen;
    private double menuRight,menuTop,menuScale=1;
    private void act(int id) {
        if(id==BOARD){
            showBoard=!showBoard;
            // The chart suspends speech recognition. Do not keep buffering the
            // microphone or replay orders spoken before returning to the river.
            if(showBoard){
                boardVoice=page==Page.RUN&&voice.listening();
                if(boardVoice)voice.stop();
            }else{
                if(boardVoice&&page==Page.RUN&&(online==null||online.ready())&&voice.available())voice.listen();
                boardVoice=false;
            }
            buttons=0;
            for(StrokeGesture g:touch)g.target=-1;
            return;
        }
        if(id==DUCK){
            if(showEffort()&&!waiting){
                if(online!=null)online.order(OnlineWire.DUCK,0,null,null,0,0);
                else race.fleet.duck(race.slot);
            }
            return;
        }
        if(id==TRAITS){showTraits=!showTraits;return;}
        if(page==Page.RUN&&showEffort()){
            if(id==REPORT_CREW){crewPanel.toggle();return;}
            if(crewPanel.act(id))return;
            if(id==DRIFT){
                if(!race.fleet.ashore(race.slot)){
                    waiting=false;
                    takeOver();
                    if(online!=null){online.order(OnlineWire.DRIFT,0,null,null,0,0);return;}
                    if(race.fleet.stops[race.slot].approaching())race.fleet.stops[race.slot].toggle(race.fleet,race.slot);
                    race.fleet.orders[race.slot].drift(race.boat);
                }
                return;
            }
            if(id==SHORE){
                if(online!=null)online.order(OnlineWire.BANK,0,null,null,0,0);
                else race.fleet.stops[race.slot].toggle(race.fleet,race.slot);
                return;
            }
        }
        if(id==MULTI){
            if(online==null&&race.fleet!=null&&(page==Page.RUN||page==Page.PAUSE)){
                // Editing a new race must not discard the one waiting behind the menu.
                back=page;
                if(page==Page.RUN)tripVoice=voice.listening();
            }else{
                closeConnection();back=Page.TITLE;use(local);
            }
            to(Page.FLEET);return;
        }
        if(page==Page.FLEET){
            if(id==RETURN&&back!=Page.TITLE){
                setup.copy(race.fleet);
                to(back);back=Page.TITLE;
                if(page==Page.RUN&&tripVoice&&voice.available())voice.listen();
                if(page==Page.RUN)tripVoice=false;
                return;
            }
            if(id==TOUR){raceFleet(TOUR_MODE);return;}
            if(id==LOAD){loadRace();return;}
            if(id==JOIN){join();return;}
            if(id>=HEAT&&id<HEAT+Fleet.KEYS.length){raceFleet(id-HEAT);return;}
            if(id>BOTS&&id<=BOTS+FleetSetup.MAX_BOTS){setup.bots=id-BOTS;return;}
            if(id==EFFORT){setup.effort=!setup.effort;return;}
            if(id==LINEUP){setup.toggleLineup();return;}
        }
        if(id==PROFILE&&page==Page.TITLE){
            if(profile!=null)profile.show();
            else if(history!=null){historyStart=0;back=Page.TITLE;to(Page.DIARY);}
            return;
        }
        if(page==Page.DIARY&&(id==OLDER||id==NEWER)){
            int offset=historyStart+(id==OLDER?HISTORY_ROWS:-HISTORY_ROWS);
            if(offset>=0&&offset<history.size())historyStart=offset;
            return;
        }
        if(id==CONTINUE_ROUTE&&page==Page.TITLE){
            int m=logbook.available();
            if(m==0)return;
            if(!local.atPutIn()){
                local=Race.journey(mapData,iletData,GeoRiver.START,inventory,driftData);
                recordKey="ilet-a295-"+GeoRiver.EPOCH+"-"+GeoRiver.START;
            }
            use(local);
            // Use the atlas placement search to avoid restarting inside wood or a sandbar.
            atlas=AtlasLaunch.parse(String.valueOf(GeoRiver.START+m),"8");
            start(false);
            atlas=null;
            riverOnLoad=false;
            waiting=true;
            logbook.depart(race,false,true);
            return;
        }
        if(id==HEADSET){
            headset.cycle();
            prefs.putInteger("headsetMode",headset.mode()).flush();
            return;
        }
        if(page==Page.VOICE&&(id==SIDE_VOICE||id==TEAM_VOICE||id==OWN_VOICE)){
            voice.mode(id==SIDE_VOICE?6:id==TEAM_VOICE?18:0);
            prefs.putInteger("voiceMode",voice.mode()).flush();
            heard=""; fade=0; buttons=0;
            return;
        }
        if(id==CAST_OFF){
            if(waiting&&race.fleet!=null)race.fleet.castOff();
            waiting=false;return;
        }
        if(id==RUDDER_PORT||id==RUDDER_STARBOARD){
            waiting=false;
            takeOver();
            race.rudder(id==RUDDER_PORT?4:5);
            return;
        }
        if(id==AUTOPILOT){
            if(castingOff())race.fleet.takeHelm();
            waiting=false;switchHelm(true);return;
        }
        if(id==LANGUAGE_MENU){languageOpen=!languageOpen;return;}
        if(id>=LANGUAGE&&id<LANGUAGE+Language.NAMES.length){
            languageOpen=false;
            launcherLanguage(Language.code(id-LANGUAGE));
            if(listener!=null)listener.selected(Language.code());
            return;
        }
        if(id==DAY_KIT||id==RAIN_KIT||id==SWIM_KIT){
            view.raft.preview=id==RAIN_KIT?CrewArt.Layer.RAIN:id==SWIM_KIT?CrewArt.Layer.SWIM:CrewArt.Layer.DAY;
            return;
        }
        if(id==Fitting.OPEN){
            crew.configure(race.boat);
            angle=seat%2==0?2.33:-2.33;
            turnFinger=-1;spinning=false;still=reverse=false;rehearsal=0;
            to(Page.KIT);return;
        }
        if(page==Page.KIT){
            if(id==RETURN)to(Page.CREW);
            else{
                int next=fitting.choose(id,seat,crew);
                if(fitting.article(id))view.raft.preview=CrewArt.Layer.DAY;
                if(next%2!=seat%2)angle=-angle;
                seat=next;
            }
            return;
        }
        if(id==FLOOD){
            brief.flood.select(FloodPanel.CUT);
            use(floodCourse());
            to(Page.SCOUT);
            return;
        }
        if(page==Page.SCOUT&&race==floodRace&&brief.flood.select(id))return;
        if(id==BENDS){
            use(bendCourse());
            to(Page.SCOUT);
            return;
        }
        if(race==bends&&page==Page.SCOUT&&id==StageBrief.LOG_START){
            nearLog=true;
            start(false);
            return;
        }
        if(race==bends&&page==Page.SCOUT&&id>=StageBrief.LAUNCH&&id<StageBrief.LAUNCH+BendCourse.LAUNCH.length){
            brief.bendIndex=id-StageBrief.LAUNCH;
            return;
        }
        if((race==bends||race==floodRace)&&page==Page.SCOUT&&(id==StageBrief.CREW||id==DEMO)){
            start(id==DEMO);
            return;
        }
        if(id==TripPanel.PLAN||id==TRAIN||id==LOCAL){
            plan(id==LOCAL?0:id==TRAIN?4:1);return;
        }
        if(page==Page.REPORT){
            if(id==MillReport.RETRY)retryMill();
            else if(id==MillReport.HOME||id==HOME)to(Page.TITLE);
            else report.action(id);
            return;
        }
        if(id==StageBrief.EXIT){to(Page.TITLE);return;}
        if(id==StageBrief.CREW){
            if(race.practice)sail(false);else to(Page.PLAN);
            return;
        }
        if(id==StageBrief.VOICE){
            voice.setNames(crew.names());
            act(MIC);return;
        }
        if(id==TripPanel.GO||id==TripPanel.GUIDE){sail(id==TripPanel.GUIDE);return;}
        if(id==TripPanel.LOG){
            panel.chooseSeat(crew,0);
            tripVoice=voice.listening();
            to(Page.LOG);return;
        }
        if(id==TripPanel.CLOSE){
            boolean resume=page==Page.LOG;
            if(!resume&&race.stage>0){to(Page.SCOUT);return;}
            to(resume?Page.RUN:Page.TITLE);
            if(resume&&tripVoice&&voice.available())voice.listen();
            tripVoice=false;
            return;
        }
        if(page==Page.PLAN||page==Page.LOG){
            if(id>=50)panel.hero=id-50;
            else if(id>=30)panel.chooseSeat(crew,id-30);
            else if(id==TripPanel.ASSIGN&&page==Page.PLAN){
                crew.choose(panel.seat,panel.hero);
                race.trip.preview(crew);
                voice.setNames(crew.names());
            }
            return;
        }
        if(id==STYLE){view.raft.drawn=!view.raft.drawn;return;}
        if(id==Comparison.OPEN){
            back=page;to(Page.STUDY);
            study.enter(view,new Crew(prefs));return;
        }
        if(id==Comparison.BACK_TO_GAME){
            boolean art=study.drawn();
            savedSeats=new int[crew.seats.length];
            System.arraycopy(crew.seats,0,savedSeats,0,savedSeats.length);
            study.copySeats(crew);voice.setNames(crew.names());
            start(true);view.raft.drawn=art;
            view.closeUp();
            return;
        }
        if(id<0){study.action(id,view);return;}
        if(id>=100) { phrase=id-100; voice.stop(); heard=""; return; }
        if(id>=50) { crew.choose(seat,id-50); return; }
        if(id>=30) { seat=id-30; return; }
        if(id==CLIMATE||id>=FIRST_SKY){
            if(online!=null)return;
            view.weather=id==CLIMATE?view.weather.next():Weather.values()[id-FIRST_SKY];
            if(page==Page.RUN&&showEffort())race.fleet.sky.set(view.weather);
            prefs.putString("weather",view.weather.id);prefs.flush();
            return;
        }
        switch(id){
            case AUDIO: audible=!audible; prefs.putBoolean("audio",audible); prefs.flush(); break;
            case EDIT: back=Page.TITLE; to(Page.CREW); break;
            case PLAY: case RESET:
                if(online!=null){act(MULTI);break;}
                if(race.fleet!=null){raceFleet(race.fleet.tour!=null?TOUR_MODE:race.fleet.mode);break;}
                if(race.mill!=null)retryMill();
                else if(race.trip.active&&(page==Page.FINISH||page==Page.PAUSE))plan(race.stage==0?0:1);
                else {
                    boolean shore=page!=Page.CREW&&race.journey()&&race.atPutIn()&&atlas==null&&(!riverOnLoad||from==0);
                    start(false);
                    waiting=shore;
                }
                break;
            case DEMO: start(true); break;
            case ATLAS:
                String host=Gdx.app.getType()==Application.ApplicationType.WebGL?"":"https://eljah.github.io/ushutrace/";
                GeoRiver reach=(GeoRiver)race.river;
                double s=page==Page.PAUSE?race.station:0;
                double d=page==Page.PAUSE?reach.offset(race.boat.x,race.boat.y,s):reach.center(s);
                Gdx.net.openURI(host+"atlas/?s="+Math.round(reach.origin()+s)+"&j="+
                    reach.atlasStrip(d,s)+"&e="+GeoRiver.EPOCH+"&lang="+Language.code());
                break;
            case TAKE: takeOver(); break;
            case HOME: to(Page.TITLE); break;
            case HELP: case MIC:
                back=page==Page.RUN?Page.PAUSE:page;
                to(id==HELP?Page.HELP:Page.VOICE); heard=""; break;
            case RETURN:
                if(page==Page.VOICE||page==Page.HELP){
                    Page dest=back;back=Page.TITLE;to(dest);return;
                }
                if(page==Page.STUDY&&back==Page.ORBIT){to(Page.ORBIT);back=Page.TITLE;rehearsal=0;}
                else to(page==Page.FINISH?Page.TITLE:back);
                break;
            case PAUSE: tripVoice=voice.listening();to(Page.PAUSE);break;
            case RESCUE:
                takeOver();race.rescue();view.reset();
                if(page==Page.RUN)break;
                waiting=false;
                // Fall through when returning to the river from the pause menu.
            case RESUME:
                to(Page.RUN);
                if(tripVoice&&voice.available())voice.listen();
                tripVoice=false;
                break;
            case ZOOM: view.changeZoom();break;
            case INSPECT:
                back=Page.TITLE;to(Page.ORBIT);
                crew.configure(race.boat);angle=.33;turnFinger=-1;
                spinning=true;still=reverse=false;rehearsal=0;
                break;
            case SPIN: spinning=!spinning; break;
            case MOVE: case REVERSE:
                reverse=id==REVERSE; still=false; break;
            case STEP: still=!still;break;
            case RECORD:
                heard="";
                if(voice.training()==phrase) voice.stop(); else voice.train(phrase);
                break;
            case CLEAR: voice.clear(phrase);heard="";break;
            case TEST: heard=""; if(voice.listening())voice.stop(); else voice.listen();break;
            case LISTEN:
                if(voice.active()) voice.stop();
                else if(voice.available()) voice.listen();
                else act(MIC);
                break;
        }
    }
    private boolean press(double a,double b,int finger){
        for(int i=buttons-1;i>=0;i--){
            float[] r=bounds[i];
            if(a>=r[0]&&a<=r[2]&&b>=r[1]&&b<=r[3]){
                int id=actions[i];
                if(languageOpen&&id!=LANGUAGE_MENU)languageOpen=false;
                if(page==Page.RUN&&id<=SPRINT&&id>=SPRINT-Fleet.BACK_BOTH&&
                        race.fleet!=null&&online==null&&!waiting){
                    takeOver();
                    sprintFinger=finger;
                    sprintMask=SPRINT-id;
                    sprintTick=race.fleet.tick;
                    race.fleet.sprint(race.slot,sprintMask);
                    return true;
                }
                act(id);
                return true;
            }
        }
        // Closing the language list on the water must not start a stroke.
        if(languageOpen){languageOpen=false;buttons=0;return true;}
        if(page==Page.STUDY){study.press(a,b,finger);return true;}
        if(page==Page.ORBIT||page==Page.KIT){
            spinning=false;turnX=a;turnFinger=finger;return true;
        }
        if(showBoard)return true;
        if(page!=Page.RUN) return false;
        if(online!=null&&!online.ready())return true;
        waiting=false;takeOver();
        StrokeGesture g=touch[finger];
        if(b>=18&&b<=82&&(Math.abs(a-139)<=115||Math.abs(a-w+139)<=115||Math.abs(a-w*.5)<=115)){
            g.begin(Math.abs(a-w*.5)<=115?8:a<w*.5?6:7,a,b,clock());
        }else{
            g.beginWater(a,b,clock(),w*.5,view.base,view.zoom,view.camera,race.boat.yaw-view.yaw,view.lens,view.pitch,view.lift,view.heightLens,
                view.raft.headX,view.raft.headY);
        }
        return true;
    }
    private void update(double dt){
        if(online!=null)syncNetwork(dt);
        else if(page==Page.FINISH&&race.fleet!=null&&race.fleet.tour!=null){
            Fleet f=race.fleet;
            if(!f.tour.settled(race.slot)){
                for(int n=0;n<24&&!f.tour.settled(race.slot);n++)f.step(true);
                if(f.tour.settled(race.slot))saveRace();
            }
        }
        if(showBoard)return;
        if(online!=null&&!online.ready())return;
        boolean canDuck=page==Page.RUN&&showEffort()&&!waiting&&!race.fleet.ashore(race.slot)
                &&!race.fleet.night(race.slot)&&race.fleet.orders[race.slot].brush.distance()<Double.POSITIVE_INFINITY;
        int cmd=voice.update(page==Page.VOICE||canDuck);
        headset.update(mic,voice.active(),now);
        if(cmd>=0){
            heard=voice.meaning(cmd);
            heardTarget=cmd==Voice.DUCK?-1:cmd/2;
            fade=2;
            if(page==Page.RUN){
                if(cmd==Voice.DUCK)act(DUCK);
                else{
                    waiting=false;takeOver();
                    race.voiceCommand(heardTarget,(cmd&1)!=0,voice.strokeSpeed(),voice.phraseSeconds());
                }
                race.say(heard);
            }
        }
        fade=Math.max(0,fade-dt);
        if(page==Page.STUDY){study.tick(dt);return;}
        if(page==Page.ORBIT||page==Page.KIT){
            if(spinning)angle+=dt*.46;
            if(held(LEFT))angle-=dt*1.2;
            if(held(RIGHT))angle+=dt*1.2;
            if(!still){
                rehearsal+=dt*.68;
                for(int i=0;i<6;i++)if(rehearsal>.041*i)race.boat.stroke(i,reverse);
                race.boat.rehearse(dt*.68);
            }
            return;
        }
        if(page!=Page.RUN||waiting)return;
        boolean f=held(W)||held(UP)||held(SPACE),rev=held(S)||held(DOWN);
        if((f&&!castingOff())||rev||held(A)||held(D)||held(Q)||held(E)||held(LEFT)||held(RIGHT)) takeOver();
        accumulator+=dt;
        while(accumulator+1e-10>=1./60&&!race.done&&!race.trip.camp){
            accumulator-=1./60;
            tick(f,rev);
        }
        if(race.trip.camp||race.done)accumulator=0;
        afterTicks();
    }
    private void tick(boolean f,boolean rev){
        if(demo&&race.fleet==null)pilot.steer(race);
        boolean left=held(LEFT),right=held(RIGHT);
        if(sprintFinger>=0&&!Gdx.input.isTouched(sprintFinger))sprintFinger=-1;
        if(sprintFinger>=0&&race.fleet!=null&&!demo&&!race.fleet.orders[race.slot].enjoying){
            if(sprintTick!=race.fleet.tick)race.fleet.sprint(race.slot,sprintMask);
        }else turnKeys.apply(race,f&&!castingOff(),rev,held(A),held(D),held(Q),held(E),
                held(SHIFT_LEFT)||held(SHIFT_RIGHT),left==right?0:right?1:-1);
        if(race.fleet!=null){
            if(online!=null)return;
            race.fleet.step(demo);
            Fleet f1=race.fleet;
            if(f1.withEffort&&(f1.tick-savedAt>=3600||lastNight!=f1.day[0]||
                    f1.tour!=null&&f1.tour.until[0]==f1.tick+ThreeDays.NIGHT-1)){
                lastNight=f1.day[0]; savedAt=f1.tick;saveRace();
            }
            if(race.fleet.withEffort)view.weather=race.fleet.sky.weather();
        }
        else race.step(1./60);
    }
    private final TurnKeys turnKeys=new TurnKeys();
    static final class TurnKeys {
        private int held;
        private boolean pivot;
        void release(){held=0;}
        void apply(Race r,boolean forward,boolean reverse,boolean a,boolean d,boolean q,boolean e,
                   boolean shift,int turn){
            // Decide once per press. Unequal strokes can make the boat creep
            // during a pivot. They must not turn it into a forward drive.
            if(turn!=held){
                held=turn;
                pivot=turn!=0&&r.boat.speedThroughWater()<.10; // m/s
            }
            // Drive the outside only, even with W or Shift+W held. Add
            // backwater on the inside for a pivot. Keep explicit Q/E.
            paddleKeys(r,forward&&turn==0,reverse,a||turn>0,d||turn<0,
                    q||pivot&&turn<0,e||pivot&&turn>0,shift);
        }
    }
    static void paddleKeys(Race r,boolean forward,boolean reverse,boolean a,boolean d,boolean q,boolean e,boolean shift){
        // W+A and W+D drive just the selected side. W+Q and W+E keep
        // the opposite side going forward.
        if(shift&&r.fleet!=null&&r.fleet.online==null&&!a&&!d){
            if(reverse&&!q&&!e){r.fleet.sprint(r.slot,Fleet.BACK_BOTH);return;}
            if(forward&&!reverse&&q!=e){
                r.fleet.sprint(r.slot,q?Fleet.BACK_PORT:Fleet.BACK_STARBOARD);
                return;
            }
        }
        boolean steering=r.fleet!=null&&forward&&!reverse&&(a||d||q||e);
        if(q)r.command(6,true);
        if(e)r.command(7,true);
        if(steering){
            if(!q&&(a||e))r.command(6,false);
            if(!e&&(d||q))r.command(7,false);
            return;
        }
        if(a)r.command(6,false);
        if(d)r.command(7,false);
        if(forward&&!reverse&&r.fleet!=null&&r.fleet.online==null&&shift)r.fleet.sprint(r.slot);
        else if(forward||reverse)r.command(8,reverse);
    }
    private void afterTicks(){
        if(race.fleet!=null){
            if(race.done)to(Page.FINISH);
            return;
        }
        if(!guided)logbook.milestone(race);
        logbook.landing(race,assisted);
        if(race.trip.camp){
            tripVoice=voice.listening();
            if(race.stage!=0){
                if(race.stage==3){
                    finalCamp=race;
                    assistedAtCamp=assisted;
                    demoAtCamp=demo;
                }
                use(Race.course(mapData,inventory,race.stage+1,race));
            }
            landing();
            return;
        }
        if(lastContacts!=race.boat.contacts){
            lastContacts=race.boat.contacts;
            if(lastContacts==1) race.say("Берег!   +5 с");
        }
        if(race.done){
            double result=race.time+race.penalty();
            String key=race==floodRace?Flood.RECORD:race==bends?BendCourse.RECORD:race.mill!=null?"campaign-mill-atlas-"+GeoRiver.EPOCH:
                race.trip.active?"trip-slalom-atlas-"+GeoRiver.EPOCH+"-"+(int)race.river.origin():recordKey;
            logbook.finish(race,assisted,guided,race==bends,key,result);
            record=logbook.best(key);
            if(race.mill!=null){
                report.reset();
                report.record=record;
                to(Page.REPORT);
            }else to(Page.FINISH);
        }
    }
    @Override public void render(){
        double dt=Math.min(.1,Gdx.graphics.getDeltaTime());
        now+=dt;
        update(dt);
        if(online!=null&&online.ready()&&page==Page.RUN&&!showBoard&&
                Gdx.app.getType()==Application.ApplicationType.WebGL){
            // Software WebGL can occupy the browser event loop for an
            // entire network window. Yield paint frames after such a stall.
            // Continue input, audio capture and the match on every callback.
            double stamp=clock(),cost=stamp-lastPaint;
            if(drawAfter!=0){
                if(stamp<drawAfter)return;
                drawAfter=0;
            }else if(lastPaint!=0&&cost>.18){
                drawAfter=stamp+Math.min(1.25,cost*.85);
                return;
            }
            lastPaint=stamp;
        }else lastPaint=drawAfter=0;
        Gdx.gl.glClearColor(.06f,.15f,.18f,1); Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        buttons=0;
        p.begin(w,h);
        if(page==Page.RUN||page==Page.PAUSE||page==Page.FINISH){
            if(!showBoard&&(online==null||online.ready()))
                view.draw(race.time,page==Page.RUN?dt:0);
            if(page==Page.RUN&&!waiting&&audioUnlocked&&(online==null||online.ready()))
                sounds.update(race,headset.play(audible,voice.active()),view);
            if(showBoard){
                buttons=0;
                board.draw(p,race.fleet,w,h);
                button(BOARD,t("Назад"),w*.5+338,h*.5+238,143,48,false);
            }else if(page==Page.RUN){
                if(online==null||online.ready())hud();
                else{
                    buttons=0;
                    p.rect(0,0,w,h,INK,.67);
                    p.box(w*.5-270,h*.5-100,540,210,26,INK,.98);
                    String message=online.error==null?t("Подключение…"):t("Ошибка подключения")+" · "+online.error;
                    p.midFit(message,w*.5,h*.5+45,26,IVORY,500);
                    button(MULTI,t("Назад"),w*.5-116,h*.5-65,232,58,false);
                }
            }else endScreen();
        } else if(page==Page.STUDY) {
            study.render(this,p,view);
        } else if(page==Page.KIT){
            fitting.render(this,p,view,crew,seat,angle,rehearsal);
        } else if(page==Page.ORBIT) {
            inspection();
        } else {
            p.backdrop();
            if(page==Page.TITLE) title();
            else {
                p.rect(0,0,w,h,0x082627,.82);
                if(page==Page.CREW) team();
                if(page==Page.FLEET) fleetMenu();
                if(page==Page.SCOUT){
                    if(race==floodRace)brief.bends(this,p,race,(float)logbook.best(Flood.RECORD));
                    else if(race==bends)brief.bends(this,p,race,(float)logbook.best(BendCourse.RECORD));
                    else brief.render(this,p,race);
                }
                if(page==Page.REPORT)report.render(this,p,race,crew,assisted);
                if(page==Page.PLAN||page==Page.LOG)panel.render(this,p,crew,race,page==Page.LOG,demo);
                if(page==Page.VOICE) microphone();
                if(page==Page.DIARY) diary();
                if(page==Page.HELP) instructions();
            }
        }
        if(languageOpen)languageOptions();
        p.end();
    }
    void hit(int id,double x,double y,double width,double height){
        float[] r=bounds[buttons];
        r[0]=(float)x;r[1]=(float)y;r[2]=(float)(x+width);r[3]=(float)(y+height);
        actions[buttons++]=id;
    }
    void button(int id,String text,double x,double y,double width,double height,boolean bright){
        hit(id,x,y,width,height);
        double mx=screenX(Gdx.input.getX()),my=screenY(Gdx.input.getY());
        boolean hover=mx>=x&&mx<x+width&&my>=y&&my<y+height;
        p.box(x,y-3,width,height,15,0x0b1e24,.48);
        p.box(x,y,width,height,15,bright?(hover?0xffd282:GOLD):(hover?0x336059:0x204547),.99);
        p.midFit(text,x+width*.5,y+height*.51,Math.min(height*.46,Math.min(height>85?37:26,width*1.48/text.length())),bright?INK:IVORY,width-14);
    }
    private void fleetMenu(){
        double x=w*.5,y=h*.5;
        p.textFit(t("Гонка с ботами"),x-490,y+300,40,IVORY,368);
        languageBar(x-101,y+276);
        button(RETURN,t("Назад"),x+354,y+272,136,52,false);
        p.textFit(t("Всего команд"),x-490,y+218,25,IVORY,196);
        for(int n=1;n<=FleetSetup.MAX_BOTS;n++)
            button(BOTS+n,""+(n+1),x-276+80*(n-1),y+190,70,56,setup.bots==n);
        p.midFit(t("Соперники")+"  "+setup.bots,x+390,y+218,23,MINT,194);
        button(EFFORT,t(setup.effort?"Усталость и отклик · вкл.":"Усталость и отклик · выкл."),x-490,y+126,380,50,setup.effort);
        button(LINEUP,t(setup.equal()?"Равные экипажи":"Разные экипажи"),x-87,y+126,284,50,setup.equal());
        if(setup.effort)p.midFit(t(setup.equal()?"Ваш состав и опыт":"Свои составы и опыт"),x+349,y+151,19,MINT,273);
        else{
            p.midFit(t("Без усталости"),x+349,y+163,18,IVORY,273);
            p.midFit(t("Кроме трёх дней"),x+349,y+140,17,MINT,273);
        }
        String[] hints={"Пропусти лодку впереди и пройди за ней.","Обойди завалы на поворотах.",
            "Займи первую свободную стоянку.","Причаль под деревьями за порогом.",
            "Финишируй первым у моста.","Мочалище · Юшут · Илеть"};
        for(int i=0;i<Fleet.KEYS.length;i++){
            double u=x-490+501*(i%2),v=y+44-106*(i/2);
            button(HEAT+i,t(Fleet.TITLES[i]),u,v,477,63,i==0);
            p.midFit(t(hints[i]),u+238,v-22,19,MINT,470);
        }
        boolean saved=prefs.contains(FleetSave.KEY);
        button(TOUR,t("Три дня на Юшуте"),x-490,y-269,350,55,true);
        if(saved)button(LOAD,t("Продолжить сплав"),x-128,y-269,310,55,false);
        if(sockets!=null)button(JOIN,t("По сети · пропил"),x+196,y-269,292,55,false);
        p.midFit(t(saveError?"Сохранение недоступно":"Две ночёвки · обед обязателен · минута обеда вне зачёта"),x,y-310,19,MINT,976);
    }
    private void title(){
        float dark=pack(0x0c2328,.64),clear=pack(0x0c2328,0);
        p.gradient(0,0,w*.56,0,w*.56,h,0,h,dark,clear,clear,dark);
        double x=w*.073,y=h*.5;
        p.text(t("МАРИЙ ЭЛ     /     МАЙ"),x+4,y+265,18,GOLD);
        p.tint(0xffffff,1);
        p.batch.draw(p.title,(float)x,(float)(y+66),465,186);
        int m=(int)race.river.origin();
        String km=m/1000+Language.decimal()+(m%1000<100?"0":"")+(m%1000<10?"0":"")+m%1000;
        p.textFit((m==GeoRiver.START?t("Стапель · Мочалище"):t("Стапель"))+"   ·   "+km+t(" км"),x+4,y+52,25,IVORY,544);
        button(TripPanel.PLAN,t("Три дня до Мельницы"),x,y-48,306,64,true);
        button(PLAY,t("До моста А-295"),x+317,y-48,237,64,false);
        button(TRAIN,t("Порог Мельница"),x+317,y-117,237,53,false);
        button(LOCAL,t("Три дня здесь"),x+317,y-180,237,53,false);
        button(EDIT,t("Экипаж"),x,y-117,148,53,false);
        button(MIC,t("Голос"),x+158,y-117,148,53,false);
        button(HELP,t("Как грести"),x,y-180,148,53,false);
        button(INSPECT,t("Осмотр 360"),x+158,y-180,148,53,false);
        button(DEMO,t("Смотреть сплав"),x,y-243,306,53,false);
        button(BENDS,t("Крутые излучины"),x+317,y-243,237,53,false);
        button(ATLAS,t("Атлас реки"),x,y-306,306,53,false);
        button(FLOOD,t("После половодья"),x+317,y-306,237,53,false);
        p.box(w-588,9,579,32,12,INK,.82);
        p.textFit("(c) OpenStreetMap contributors · Sentinel 2026 · ESA WorldCover 2021 · Mapzen / USGS",w-577,25,14,IVORY,557);
        skySelector();
        languageBar(w-448,h-176);
        if(profile!=null||history!=null)button(PROFILE,t(profile!=null&&profile.signedIn()?"Мой дневник":"Дневник сплава"),w-310,h-241,284,51,false);
        button(MULTI,t("Гонка с ботами"),w-310,h-368,284,52,true);
        int marker=logbook.available();
        if(marker>0)button(CONTINUE_ROUTE,t("От вехи")+"  "+StageBrief.km(marker)+t(" км"),w-310,h-305,284,52,true);
        float best=(float)logbook.best(recordKey);
        if(best>0)p.text(t("Лучшее время   ")+time(best),x+3,y-332,19,MINT);
        for(int i=0;i<38;i++){
            double a=(i*497+now*8)%w,b=(i*173+now*11+Math.sin(now+i)*8)%h;
            if(a>x+330)p.oval(a,b,2.2,1.6,0xffda87,.38+.32*Math.sin(now*2+i));
        }
    }
    private void languageBar(double x,double y){
        for(int slot=0;slot<Language.NAMES.length;slot++){
            int i=Language.menuLanguage(slot);
            button(LANGUAGE+i,Language.NAMES[i],x+slot*107,y,101,44,Language.index()==i);
        }
    }
    // The self-name of the current language and a globe stay recognisable
    // even when a shared URL opens the game in an unfamiliar language.
    void languagePicker(double x,double y,double width,double height){
        double z=menuScale=width/152;
        menuRight=x+width;
        menuTop=y-7*z;
        hit(LANGUAGE_MENU,x,y,width,height);
        p.box(x,y,width,height,15*z,languageOpen?0x336059:0x204547,.99);
        double u=x+23*z,v=y+height*.5;
        p.oval(u,v,12*z,12*z,MINT,1);
        int fill=languageOpen?0x336059:0x204547;
        p.oval(u,v,10*z,10*z,fill,1);
        p.oval(u,v,6*z,11*z,MINT,1);
        p.oval(u,v,4*z,10*z,fill,1);
        p.line(u-11*z,v,u+11*z,v,2*z,MINT,1);
        p.midFit(Language.NAMES[Language.index()],x+width*.5+8*z,v,21*z,IVORY,width-64*z);
        double arrow=languageOpen?-3*z:3*z;
        p.line(menuRight-23*z,v+arrow,menuRight-17*z,v-arrow,2.5*z,MINT,1);
        p.line(menuRight-17*z,v-arrow,menuRight-11*z,v+arrow,2.5*z,MINT,1);
    }
    private void languageOptions(){
        double z=menuScale,x=menuRight-204*z,height=(64*Language.NAMES.length+8)*z;
        p.box(x,menuTop-height,204*z,height,18*z,0x092326,.99);
        hit(LANGUAGE_MENU,x,menuTop-height,204*z,height);
        for(int slot=0;slot<Language.NAMES.length;slot++){
            int i=Language.menuLanguage(slot);
            button(LANGUAGE+i,Language.NAMES[i],x+8*z,menuTop-(slot+1)*64*z,188*z,56*z,Language.index()==i);
        }
    }
    private void helmBar(double x,double y,double width){
        p.box(x,y,width,55,16,INK,.97);
        double half=width*.5;
        for(int i=0;i<2;i++){
            boolean auto=i==1,selected=auto==demo;
            double left=x+i*half,cx=left+half*.5;
            hit(auto?AUTOPILOT:TAKE,left,y,half,55);
            if(selected)p.box(left+4,y+4,half-8,47,12,GOLD,1);
            // Show the consequence before enabling assistance and retain the
            // status on the active mode when handing the helm back.
            boolean unranked=assisted?selected:auto;
            p.midFit(auto?t("Автопилот"):t("Вручную"),cx,y+(unranked?36:28),21,
                selected?INK:IVORY,half-18);
            if(unranked)p.midFit(t("Вне зачёта"),cx,y+15,15,selected?INK:MINT,half-16);
        }
    }
    private void skySelector(){
        double x=w-310,y=h-119;
        p.box(x,y,284,95,20,INK,.94);
        p.text(t("Погода"),x+20,y+70,17,MINT);
        p.mid(t(view.weather.label),x+208,y+70,20,IVORY);
        for(Weather sky:Weather.values()){
            double u=x+14+sky.ordinal()*65;
            if(sky==view.weather)p.box(u,y+10,59,42,12,0x3b6563,1);
            Atmosphere.icon(p,sky,u+29,y+31,33);
            hit(FIRST_SKY+sky.ordinal(),u,y+8,64,47);
        }
    }
    void layers(double x,double y,double width,double height){
        CrewArt.Layer layer=view.raft.preview;
        double gap=height*.15,span=width-gap*2;
        button(DAY_KIT,t("Куртка"),x,y,span*.235,height,layer==CrewArt.Layer.DAY);
        button(RAIN_KIT,t("Дождевик"),x+span*.235+gap,y,span*.295,height,layer==CrewArt.Layer.RAIN);
        button(SWIM_KIT,t("Купальный костюм"),x+span*.53+2*gap,y,span*.47,height,layer==CrewArt.Layer.SWIM);
    }
    private void inspection(){
        float low=pack(0x112c37,1),high=pack(0x305b60,1);
        p.gradient(0,0,w,0,w,h,0,h,low,low,high,high);
        double x=w*.5,y=h*.5,r=Math.min(w*.442,h*.575);
        for(int i=0;i<96;i++){
            double u=Math.PI*i/48,v=u+Math.PI/48;
            double a=Math.sin(u),b=Math.cos(u),k=i%12==0?1.044:1.014;
            p.line(x+r*a,y+.66*r*b,x+r*Math.sin(v),y+.66*r*Math.cos(v),1.4,MINT,.29);
            p.line(x+r*a,y+.66*r*b,x+r*k*a,y+.66*r*k*b,1.6,MINT,i%12==0?.87:.43);
        }
        view.orbit(rehearsal,angle);
        int deg=(int)Math.round(Turn.angle(angle)*360/Turn.COUNT)%360;
        boolean tall=h>w*1.16;
        double z=tall?1.52:1;
        p.textFit(t("Катамаран"),31,h-46*z,30*z,IVORY,156*z);
        p.midFit(deg+" / 360",235*z,h-46*z,20*z,GOLD,94*z);
        p.textFit(t("Потяни, чтобы повернуть"),32,h-80*z,18*z,MINT,255*z);
        if(tall)layers(24,h-219,w-48,76);
        else{
            double width=Math.min(560,w-672);
            layers(x-31-width*.5,h-80,width,52);
        }
        button(Comparison.OPEN,t("Сравнить"),w-349*z,h-80*z,170*z,52*z,false);
        button(RETURN,t("Назад"),w-166*z,h-80*z,140*z,52*z,false);
        button(SPIN,spinning?t("Остановить поворот"):t("Вращать"),x-453,26,259,56,false);
        button(MOVE,t("Грести"),x-182,26,150,56,!reverse);
        button(REVERSE,t("Табанить"),x-20,26,164,56,reverse);
        button(STEP,still?t("Продолжить греблю"):t("Пауза гребли"),x+156,26,290,56,false);
    }
    private void heading(String name){
        p.text(name,w*.5-491,h*.5+300,44,IVORY);
        button(RETURN,t("Назад"),w*.5+354,h*.5+272,136,52,false);
    }
    private static final String[] MISSION_KEYS={"day1","day2","day3","mill","journey","bends","flood","practice","local"};
    private static final String[] MISSION_NAMES={"День 1 · Половодье","День 2 · Спад воды","День 3 · Косы",
        "Порог Мельница","До моста А-295","Крутые излучины","После половодья","Мельница · Тренировка","Три дня здесь"};
    private void diary(){
        heading(t("Дневник сплава"));
        double x=w*.5-490,y=h*.5;
        int marker=logbook.available();
        p.textFit(t("Вехи ")+marker/600+" / 84    ·    "+StageBrief.km(marker)+t(" км"),x,y+225,24,GOLD,965);
        p.rect(x,y+194,978,6,0x355b58,1);
        p.rect(x,y+194,978*marker/50400.,6,GOLD,1);
        for(int i=0;i<MISSION_KEYS.length;i++){
            double a=x+(i%3)*330,b=y+153-(i/3)*39;
            boolean done=prefs.getBoolean("completed."+MISSION_KEYS[i],false);
            p.box(a,b,318,33,8,done?0x176452:0x204547,.97);
            p.oval(a+17,b+16,5,5,done?GOLD:0x5b8581,1);
            p.textFit(t(MISSION_NAMES[i]),a+33,b+16,18,done?IVORY:MINT,272);
        }
        p.text(t("История сплава"),x,y+38,25,IVORY);
        int size=history.size(),end=Math.min(size,historyStart+HISTORY_ROWS);
        if(size==0)p.textFit(t("Здесь появятся пройденные вехи и результаты сплавов."),x,y-25,21,MINT,965);
        else p.text((historyStart+1)+" - "+end+" / "+size,x+810,y+38,19,MINT);
        for(int i=historyStart;i<end;i++){
            String id=history.mission(i),label=t("Веха пройдена");
            for(int j=0;j<MISSION_KEYS.length;j++)if(id.equals(MISSION_KEYS[j]))label=t(MISSION_NAMES[j]);
            double b=y-6-(i-historyStart)*35;
            if((i&1)==0)p.box(x,b-16,978,32,6,0x1c4445,.85);
            p.textFit(history.date(i),x+12,b,18,MINT,235);
            p.textFit(label,x+263,b,20,IVORY,499);
            int ms=history.millis(i);
            if(history.metres(i)>0)p.textFit(StageBrief.km(history.metres(i))+t(" км"),x+786,b,19,GOLD,182);
            else if(ms>0)p.textFit(time(ms/1000.)+Language.decimal()+(ms%1000<100?"0":"")+(ms%1000<10?"0":"")+ms%1000,x+786,b,19,GOLD,182);
        }
        if(historyStart>0)button(NEWER,t("Новее"),x,y-310,215,55,false);
        if(end<size)button(OLDER,t("Раньше"),x+226,y-310,215,55,false);
        p.textFit(t("История хранится во временных файлах."),x+468,y-282,17,MINT,507);
    }
    private void team(){
        double x=w*.5-490,y=h*.5;
        heading(t("Собери экипаж"));
        button(TRAITS,t("Свойства"),x+415,y+272,201,52,showTraits);
        button(Fitting.OPEN,t("Одежда"),x+628,y+272,201,52,false);
        p.text(t("1   Выбери место"),x,y+228,24,GOLD);
        p.textFit(t("2   Посади гребца или поменяй двоих местами"),x+415,y+228,23,GOLD,570);
        p.mid(t("Левый борт"),x+90,y+178,20,MINT);
        p.mid(t("Правый борт"),x+278,y+178,20,MINT);
        for(int i=0;i<6;i++){
            double u=x+i%2*188,l=y+63-i/2*109;
            p.box(u,l,179,92,13,i==seat?GOLD:0x265054,.96);
            p.image(p.heads[crew.seats[i]],u+8,l+17,58,58,0xffffff,1);
            p.text(t(crew.at(i).name),u+72,l+58,21,i==seat?INK:IVORY);
            p.text(i<2?t("Нос"):i<4?t("Центр"):t("Корма"),u+72,l+30,16,i==seat?INK:MINT);
            hit(30+i,u,l,179,92);
        }
        for(int i=0;i<9;i++){
            Crew.Friend c=Crew.TEAM[i];
            double u=x+415+i%3*190,l=y+82-i/3*116;
            int place=crew.index(i);
            boolean selected=place==seat;
            p.box(u,l,181,106,12,selected?GOLD:place<0?0x182f35:0x285254,1);
            p.image(p.heads[i],u+7,l+15,76,76,0xffffff,1);
            p.text(t(c.name),u+89,l+75,20,selected?INK:IVORY);
            p.text(c.age+(c.age==21?t(" год"):c.age>=22&&c.age<=24?t(" года"):t(" лет")),u+89,l+49,16,selected?INK:MINT);
            p.text(place<0?t("Запас"):t("Место ")+(place+1),u+89,l+24,16,selected?INK:MINT);
            hit(50+i,u,l,181,106);
        }
        Crew.Friend c=crew.at(seat);
        p.text(t(c.role)+"   ·   "+c.trips+" "+(c.trips==1?t("сплав"):c.trips<5?t("сплава"):t("сплавов")),x,y-196,25,GOLD);
        if(showTraits){
            CrewProfile a=CrewProfile.of(crew.seats[seat]);
            String sep="   ·   ";
            p.textFit(t("Обучение")+" "+hundredths(a.kLearn)+sep+t("Замедление")+" "+hundredths(a.kDrop)+sep+
                    t("Аппетит")+" "+hundredths(a.kH)+sep+t("Насыщение")+" "+hundredths(a.kSat),x,y-235,20,IVORY,966);
            p.textFit(t("Чувствительность")+"   "+t("Голод")+" "+hundredths(a.kHungry)+sep+t("Погода")+" "+
                    hundredths(a.kWeather)+sep+t("Сырость")+" "+hundredths(a.kWet),x,y-272,19,MINT,685);
            p.textFit(t("Еда")+" "+hundredths(a.kEat)+sep+t("Питьё")+" "+hundredths(a.kDrink)+sep+
                    t("Одежда")+" "+hundredths(a.kChange)+sep+t("Укладка")+" "+hundredths(a.kTask),x,y-305,19,GOLD,685);
        }else{
        p.textFit(t(c.detail),x,y-236,23,IVORY,960);
        p.textFit(c.kg+t(" кг      Сила ")+c.power+t("%      Техника ")+c.skill+"%",x,y-272,20,MINT,685);
        p.textFit(t("Максимум за гребок")+"   "+hundredths(StrokeLimits.maxLength(seat))+t(" м")
                +"   ·   "+hundredths(StrokeLimits.MAX_SPEED)+t(" м/с"),x,y-305,20,GOLD,685);
        }
        button(PLAY,t("Стапель"),x+712,y-293,266,68,true);
    }
    private void headsetButton(double x,double y,double width,double height){
        String label;
        if(headset.mode()==Headset.ON)label=t("Гарнитура вкл.");
        else if(headset.mode()==Headset.OFF)label=t("Гарнитура выкл.");
        else if(!voice.active())label=t("Гарнитура · Авто");
        else label=headset.simultaneous()?t("Гарнитура · Авто вкл."):t("Гарнитура · Авто выкл.");
        button(HEADSET,label,x,y,width,height,headset.simultaneous());
    }
    private void microphone(){
        double x=w*.5-490,y=h*.5;
        p.textFit(t("Голосовые команды"),x,y+300,44,IVORY,487);
        headsetButton(x+504,y+272,325,52);
        button(RETURN,t("Назад"),x+844,y+272,136,52,false);
        if(voice.hasEngine()){
            button(SIDE_VOICE,t("Борта и все"),x,y+203,300,48,voice.mode()==6);
            button(TEAM_VOICE,t("Борта и имена"),x+315,y+203,305,48,voice.mode()==18);
            button(OWN_VOICE,t("Мои записи"),x+635,y+203,343,48,voice.mode()==0);
        }
        if(voice.mode()!=0){neuralVoice(x,y);return;}
        p.textFit(t("Выбери фразу, нажми «Записать» и произнеси её. Можно обучить только нужные команды."),x,y+175,19,IVORY,646);
        for(int cell=0;cell<Voice.COUNT;cell++){
            boolean duck=cell==Voice.DUCK;
            int id=duck?Voice.DUCK:(cell+12)%18;
            double u=x+(duck?2:cell/6)*330,v=y+(duck?152:102-(cell%6)*50);
            p.box(u,v,319,46,11,id==phrase?GOLD:0x235054,1);
            p.oval(u+21,v+23,6,6,voice.trained(id)?0x53c486:id==phrase?0xaa7533:0x557473,1);
            boolean nativeText=duck||"tt".equals(Language.code());
            p.textFit(voice.displayPhrase(id),u+41,v+(nativeText?23:31),nativeText?22:19,id==phrase?INK:IVORY,266);
            if(!nativeText)p.textFit(voice.meaning(id),u+41,v+11,14,id==phrase?INK:MINT,266);
            hit(100+id,u,v,319,46);
        }
        boolean matched=heardTarget>=0&&!heard.isEmpty()&&voice.listening()&&voice.phraseSeconds()>0&&voice.displayStatus().equals(heard);
        p.textFit(matched?heard+"   "+voiceMotion(true):voice.displayStatus(),x,y-192,21,IVORY,731);
        p.textFit(t("Записано   ")+voice.count()+" / "+Voice.COUNT,x+751,y-192,21,MINT,226);
        p.rect(x,y-220,978,5,0x355b58,1);
        p.rect(x,y-220,978*voice.level(),5,GOLD,1);
        button(RECORD,voice.training()>=0?t("Отменить"):t("Записать"),x,y-307,300,62,true);
        button(TEST,voice.listening()?t("Остановить"):t("Проверить"),x+315,y-307,305,62,false);
        button(CLEAR,t("Стереть эту фразу"),x+635,y-307,343,62,false);
    }
    private String speechReading(){
        return t("Голос")+"   "+hundredths(voice.phraseDbfs())+" dBFS   ·   "+hundredths(voice.phraseSeconds())+t(" с");
    }
    /** Nominal stroke requested by the player. Actual contact depends on the crew and water. */
    private String motionFor(int seat){
        double factor=voice.strokeSpeed(),spoken=voice.phraseSeconds();
        double metres=Race.voiceLength(seat,spoken),seconds=Race.voiceDuration(seat,factor,spoken);
        return hundredths(metres/seconds)+t(" м/с")+"  ·  "+hundredths(metres)+t(" м")+"  ·  "+hundredths(seconds)+t(" с");
    }
    private boolean splitMotion(){
        return heardTarget>=6 && Race.voiceLength(0,voice.phraseSeconds())-Race.voiceLength(2,voice.phraseSeconds())>=.005;
    }
    private String endLabel(){return t("Нос")+"/"+t("Корма");}
    private String voiceMotion(boolean showPhrase){
        String result=motionFor(heardTarget<6?heardTarget:0);
        if(splitMotion())result=endLabel()+"  "+result+"     "+t("Центр")+"  "+motionFor(2);
        return (showPhrase?speechReading()+"     "+t("Гребок")+" ":"")+result;
    }
    private void neuralVoice(double x,double y){
        boolean sides=voice.mode()==6;
        p.textFit(t("Скажи команду по-татарски. Разговор рядом тоже может вызвать гребок."),x,y+173,20,IVORY,976);
        int best=voice.candidate();
        for(int cell=0;cell<voice.mode();cell++){
            int id=(cell+12)%18;
            double u=x+(sides?cell/2:cell/6)*330,v=y+(sides?36-(cell%2)*106:99-(cell%6)*49);
            int height=sides?94:44;
            boolean first=best==id;
            double score=best<0?0:Math.exp(voice.cost(best)-voice.cost(id));
            int color=first?0x15715f:0x1b4244;
            p.box(u,v,319,height,10,color,1);
            if(best>=0){
                p.rect(u+12,v+3,295,3,0x36605e,1);
                p.rect(u+12,v+3,295*score,3,first?GOLD:MINT,.97);
            }
            p.textFit(voice.label(id),u+14,v+(sides?63:30),sides?29:19,first?GOLD:IVORY,292);
            p.textFit(voice.meaning(id),u+14,v+(sides?28:14),sides?18:14,MINT,292);
        }
        if(sides)p.midFit(t("Для команд одному гребцу выбери «Борта и имена»."),x+489,y-119,19,MINT,960);
        String result=voice.displayStatus();
        if(best>=0){
            result=t("Распознано   ")+voice.label(best);
            if(voice.runnerUp()>=0)p.textFit(t("Второй вариант   ")+voice.label(voice.runnerUp()),x+540,y-178,19,MINT,434);
        }
        p.textFit(result,x,y-178,23,IVORY,best<0?970:523);
        p.rect(x,y-207,978,5,0x355b58,1);
        p.rect(x,y-207,978*voice.level(),5,GOLD,1);
        button(TEST,voice.listening()?t("Остановить"):t("Проверить"),x,y-307,305,64,true);
        if(best>=0){
            if(splitMotion()){
                p.textFit(speechReading(),x+333,y-235,20,MINT,635);
                p.textFit(endLabel()+"   "+motionFor(0),x+333,y-267,20,GOLD,635);
                p.textFit(t("Центр")+"   "+motionFor(2),x+333,y-297,20,GOLD,635);
            }else{
                p.textFit(speechReading(),x+333,y-251,22,MINT,635);
                p.textFit(t("Гребок")+"   "+voiceMotion(false),x+333,y-290,23,GOLD,635);
            }
        }else{
            p.textFit(t("Звук обрабатывается на устройстве."),x+333,y-258,20,MINT,635);
            p.textFit("-40 … -10 dBFS    ·    "+t("Громче — сильнее гребок. Тяни слова — длиннее ход весла."),x+333,y-290,18,MINT,635);
        }
    }
    private void instructions(){
        heading(t("Как грести"));
        double x=w*.5-490,y=h*.5;
        String[] lines={
            t("К корме — гребок вперёд, к носу — табан. Быстрее жест — сильнее гребок."),
            t("Л и П — глубина и скорость течения под баллонами. На мели катамаран тормозит."),
            t("Коснись гребца, чтобы опустить весло в воду. Коснись ещё раз, чтобы поднять."),
            t("Коснись воды за кормовым, чтобы поставить весло на руль или поднять его."),
            t("Короткий жест — одному. Вдоль борта — троим. Между баллонами — всем."),
            t("За носом или кормой веди весло вбок. Чтобы погасить поворот, греби другим бортом."),
            t("Прижало к бревну — ближний гребец оттолкнётся ногами. Ствол +10 с, берег +5 с."),
            t("«Голос» — скажи «уңнар алга». Громче — сильнее, протяжнее — длиннее гребок."),
            t("W / S — все вперёд и назад. A / D — левый и правый борт. Q / E — табанить."),
            t("1–6 — по одному, с Shift — табанить. Стрелки — ход и разворот. Z — масштаб."),
            t("Пробел — вперёд. P — пауза. M — микрофон. R — вернуться на струю за 20 с.")};
        for(int i=0;i<lines.length;i++){
            double v=y+212-i*44;
            p.oval(x+5,v,4,4,GOLD,1);
            p.textFit(lines[i],x+24,v,21.8,i<8?IVORY:MINT,950);
        }
        button(RETURN,back==Page.PAUSE?t("К паузе"):t("Понятно"),x,y-319,240,60,true);
        if(back==Page.PAUSE&&showEffort())seatLegend(x+320,y-289);
    }
    private boolean showEffort(){
        return race.fleet!=null&&race.fleet.withEffort;
    }
    private void seatLegend(double x,double y){
        orderDots(x,y,MINT);
        fatigueMark(2,x+225,y);
        fatigueMark(3,x+399,y);
        p.textFit(t("Команда в очереди"),x+19,y,20,IVORY,182);
        p.textFit(t("Сбавил темп"),x+244,y,20,IVORY,135);
        p.textFit(t("Выдохся"),x+418,y,20,IVORY,150);
    }
    private void orderDots(double x,double y,int color){
        for(int i=-1;i<=1;i++)p.rect(x+8*i-2.5,y-2.5,5,5,color==MINT?0x94eaff:color,1);
    }
    private void fatigueMark(int state,double x,double y){
        if(state==2){
            p.line(x-8,y+4,x+1,y-4,4,GOLD,1);
            p.line(x+8,y+4,x-1,y-4,4,GOLD,1);
        }else if(state==3){
            p.line(x-6,y-6,x+6,y+6,4,0xff836f,1);
            p.line(x-6,y+6,x+6,y-6,4,0xff836f,1);
        }
    }
    static String time(double seconds){
        int t=(int)seconds,s=t%60;
        int m=t/60%60;
        return (t>=3600?t/3600+":"+(m<10?"0":""):"")+m+":"+(s<10?"0":"")+s;
    }
    static String hundredths(double metres){
        int v=(int)Math.round(100*Math.abs(metres));
        return (metres<0&&v!=0?"-":"")+v/100+Language.decimal()+(v%100<10?"0":"")+v%100;
    }
    // The central sightline stays open even at the minimum 1080-unit width.
    // Stack readouts and the active microphone control beneath the right-hand controls.
    private double instruments(Boat b,double x,double top){
        double d=Math.max(0,race.river.distance(race.station)),total=race.river.distance(race.length());
        String progress=race.countedGaps()==0?t("Без завалов"):t("Чисто ")+race.hits+" / "+race.countedGaps();
        if(race.mill!=null)progress=race.mill.cleared?t("Выровняй курс"):race.station<race.mill.s?
            t("Гряда · ")+(int)Math.ceil(race.mill.s-race.station)+t(" м"):t("Проведи корму");
        p.box(x,top-72,285,72,14,INK,.80);
        Fleet fleet=race.fleet;
        if(fleet!=null){
            int n=fleet.goal(race);
            String target=n<0?"":t(RouteSites.side(n)<0?"Л ":"П ");
            p.textFit(target+(int)Math.ceil(fleet.distance(race.slot))+t(" м"),x+13,top-18,19,IVORY,111);
            progress=t("Место")+" "+fleet.rank(race.slot)+" / "+fleet.races.length;
        }else if(race.journey()){
            p.textFit(StageBrief.km(d)+t(" км"),x+13,top-18,19,IVORY,111);
            progress=t("Вехи ")+race.milestones+" / "+race.totalMilestones();
        }else p.text((int)d+" / "+(int)total+t(" м"),x+13,top-18,19,IVORY);
        p.midFit(progress,x+202,top-18,18,GOLD,150);
        p.rect(x+13,top-38,259,4,0x476057,1);
        double fraction=d/total;
        if(fleet!=null)fraction=Math.max(0,(race.station-fleet.start)/(fleet.finish-fleet.start));
        else if(race.journey()){
            double marker=race.milestones*River.LENGTH;
            fraction=Math.max(0,d-marker)/Math.max(.01,Math.min(River.LENGTH,total-marker));
        }
        p.rect(x+13,top-38,259*Math.min(1,fraction),4,GOLD,1);
        p.rect(x+142,top-65,1,20,MINT,.56);
        for(int side=-1;side<=1;side+=2){
            Boat.Sounding s=b.sounding(side);
            double centre=x+143+side*69.5;
            p.mid((side<0?t("Л "):t("П "))+hundredths(s.minDepth)+t(" м"),centre-34,top-55,16,s.minDepth<.25?GOLD:IVORY);
            p.mid(hundredths(s.meanSpeed)+t(" м/с"),centre+34,top-55,16,MINT);
        }
        double bottom=top-72;
        if(fleet!=null){
            bottom-=34;
            p.box(x,bottom,285,30,11,INK,.78);
            String title=fleet.tour==null?t(Fleet.TITLES[fleet.mode]):t("День ")+(fleet.day[race.slot]+1)+" · "+t("Обед")+" "+fleet.tour.meals[race.slot]+"/3";
            Race retry=null;
            for(Race other:fleet.races)if(other!=race&&other.flash>0&&"Возврат на струю".equals(other.message)
                    &&(retry==null||other.flash>retry.flash))retry=other;
            if(retry!=null)p.midFit("#"+(retry.slot+1)+"   "+t("Возврат выше по течению"),x+142,bottom+15,16,GOLD,264);
            else p.midFit("#"+(race.slot+1)+"   "+title,x+142,bottom+15,16,MINT,264);
        }else if(race.journey()){
            GeoRiver river=(GeoRiver)race.river;
            bottom-=34;
            p.box(x,bottom,285,30,11,INK,.78);
            p.textFit(t(river.origin()+race.station>=GeoRiver.MOUTH?"Илеть · А-295":river.journeyDay(race.station)==1?"День 1 · Половодье":
                    river.journeyDay(race.station)==2?"День 2 · Спад воды":"День 3 · Косы"),x+12,bottom+15,15,MINT,156);
            p.midFit("-"+StageBrief.km(Math.max(0,total-d))+t(" км"),x+226,bottom+15,15,IVORY,101);
        }
        if(voice.active()||!voice.status().equals("Микрофон выключен")){
            boolean showStroke=heardTarget>=0&&fade>0&&voice.listening()&&voice.phraseSeconds()>0
                &&(voice.mode()==0||voice.accepted())&&voice.displayStatus().equals(heard);
            // Reserve the stroke readout row so a newly recognized call
            // never moves the headset toggle under the player's finger.
            boolean split=showStroke&&splitMotion();
            int extra=split?42:showStroke?21:0;
            bottom-=45+extra;
            p.box(x,bottom,285,38+extra,12,INK,.84);
            p.textFit(voice.displayStatus(),x+12,bottom+19+extra,15,MINT,260);
            if(split){
                p.textFit(endLabel()+"  "+motionFor(0),x+12,bottom+39,15,GOLD,260);
                p.textFit(t("Центр")+"  "+motionFor(2),x+12,bottom+18,15,GOLD,260);
            }else if(showStroke)p.textFit(voiceMotion(false),x+12,bottom+18,15,GOLD,260);
            p.rect(x+12,bottom+3,260*voice.level(),3,GOLD,1);
            if(voice.active()){
                bottom-=49+(42-extra);
                headsetButton(x,bottom,285,42);
            }
        }
        if(b.grounded()){
            p.box(x+119,bottom-43,166,36,12,INK,.9);
            p.midFit(t(b.timberLoad()>0?"На стволе":"Задели дно"),x+202,bottom-25,19,GOLD,154);
            bottom-=43;
        }
        return bottom;
    }
    private void rudderPad(boolean port){
        // Stay beside the corresponding side pad even when the projecting stern
        // is obscured by the HUD, the forest or another crew member.
        int seat=port?4:5;
        double x=port?264:w-384;
        boolean active=race.boat.rudder(seat);
        hit(port?RUDDER_PORT:RUDDER_STARBOARD,x,18,120,64);
        p.box(x,18,120,64,18,active?GOLD:INK,active?1:.90);
        double cx=x+(port?23:97);
        int ink=active?INK:GOLD;
        p.line(cx,38,cx,67,3,ink,1);
        p.line(cx-4,67,cx+4,67,3,ink,1);
        p.box(cx-5,32,10,18,4,ink,1);
        p.midFit(t("Руль"),x+(port?73:47),50,22,active?INK:IVORY,80);
    }
    private void hud(){
        Boat b=race.boat;
        double mid=w*.5,top=h-75;
        p.box(22,top,260,55,16,INK,.93);
        int kph=(int)Math.round(Math.sqrt(b.vx*b.vx+b.vy*b.vy)*36);
        p.textFit(time(race.fleet!=null&&race.fleet.tour!=null?race.fleet.tour.score(race.slot)/60.:race.time),43,top+28,24,IVORY,103);
        p.textFit(kph/10+Language.decimal()+kph%10+t(" км/ч"),153,top+28,21,MINT,118);
        double instrumentsBottom=instruments(b,w-306,top-8);
        helmBar(mid-225,top,288);
        languagePicker(mid+73,top,152,55);
        button(LISTEN,voice.listening()?t("Выкл."):t("Голос"),w-306,top,102,55,voice.listening());
        button(ZOOM,view.zoomLabel(),w-194,top,57,55,false);
        button(PAUSE,t("Пауза"),w-127,top,106,55,false);
        if(demo) button(TAKE,t("Взять управление"),mid-147,18,294,64,true);
        else if(race.flash>0){
            p.box(w-336,97,314,47,15,INK,.90);p.midFit(t(race.message),w-179,121,20,GOLD,300);
        }
        else{
            int mask=race.footSeats(true);
            boolean active=mask!=0;
            if(!active)mask=race.footSeats(false);
            if(mask!=0){
                boolean kicked=false;
                if(active)for(int i=0;i<6;i++)if((mask&(1<<i))!=0&&b.push(i).impulse()>0)kicked=true;
                String label=t(active?(kicked?"Толчок ногами":"Упор ногами"):"Гребок у ствола — толчок ногами");
                Crew aboard=race.fleet==null?crew:race.fleet.crews[race.slot];
                for(int i=0;i<6;i++)if((mask&(1<<i))!=0)label+=" · "+t(aboard.at(i).name);
                p.box(mid-220,96,440,39,12,INK,.92);
                p.midFit(label,mid,116,20,GOLD,420);
            }
        }
        // Heading relative to the ground, independent of the bend-following camera.
        double rate=Math.toDegrees(b.yawRate());
        int tenth=(int)Math.round(Math.abs(rate)*10);
        String turn=tenth==0?t("Прямо"):(rate>0?t("Вправо "):t("Влево "))+tenth/10+Language.decimal()+tenth%10+t(" град/с");
        p.box(22,top-45,260,38,12,INK,.90);
        p.midFit(turn,race.fleet==null&&race.penalty()>0?111:152,top-26,17,IVORY,176);
        if(race.fleet==null&&race.penalty()>0)p.mid("+"+race.penalty()+t(" с"),238,top-26,17,GOLD);
        if(waiting){
            if(race.fleet!=null){
                if(online==null)button(MULTI,t("Настроить гонку"),mid-144,h-137,288,50,false);
                p.box(mid-290,94,580,38,12,INK,.91);
                p.midFit(t(race.fleet.mode==Fleet.RIVER?"Старт · экипаж сам отойдёт от берега":
                        race.fleet.landing()?"У чалки замедлись до 6 км/ч и подойди к золотой отметке.":
                        "Коснись гребца у берега, чтобы зацепиться. Ещё раз — отпустить."),mid,113,18,IVORY,560);
            }else if(atlas!=null){
                GeoRiver f=(GeoRiver)race.river;
                double at=f.origin()+race.station;
                boolean moved=Math.abs(atlas.at-at)>.01||f.atlasStrip(f.offset(b.x,b.y,race.station),race.station)!=atlas.band+1;
                p.box(mid-219,94,438,38,12,INK,.91);
                p.midFit(t(moved?"Свободная вода ·":"Сплав по атласу ·")+" "+StageBrief.km(at)+t(" км"),mid,113,19,moved?GOLD:IVORY,418);
            }else if(race.atPutIn()&&!race.partial()){
                p.box(mid-170,94,340,38,12,INK,.91);
                p.midFit(t("Мочалище · левый берег"),mid,113,19,IVORY,320);
            }
            button(CAST_OFF,t(race.fleet==null?"Стапель":"Старт"),mid-115,18,230,64,true);
        }else if(castingOff()&&race.flash<=0){
            p.box(mid-245,96,490,39,12,INK,.9);
            p.midFit(t("Отходим · поворот вернёт управление"),mid,116,18,MINT,470);
        }else if(race.time<9&&!demo&&!view.close&&race.flash<=0&&!race.onWood()) {
            p.box(mid-263,96,526,39,12,INK,.85);
            p.midFit(t(race.time<4?"Касание гребца — опустить или поднять весло":
                "Коснись воды за кормовым, чтобы поставить весло на руль или поднять его."),mid,116,20,IVORY,506);
        }
        map();
        if(race.fleet!=null)hit(BOARD,22,h-312,152,164);
        int grip=-1;
        for(int i=0;i<6;i++){
            if(b.grip(i).holding()||grip<0&&b.grip(i).slipped())grip=i;
            if(!b.planted(i))continue;
            double px=view.raft.headX[i],py=view.raft.headY[i]+view.zoom*.25+7;
            p.oval(px,py,10,10,INK,1);
            if(b.grip(i).holding()){
                p.oval(px,py,8,8,0x8fe3a5,1);
                p.oval(px,py,4,4,INK,1);
            }else if(b.rudder(i)){
                p.oval(px,py,8,8,GOLD,1);
                p.line(px,py-5,px,py+5,3,INK,1);
            }else{
                p.oval(px,py,8,8,0x5ddaff,1);
                p.line(px-4,py,px+4,py,3,INK,1);
            }
        }
        if(grip>=0){
            double base=h-(race.trip.active?532:showEffort()?631:473);
            p.box(22,base,229,39,12,INK,.9);
            p.midFit(t(b.grip(grip).slipped()?"Зацеп сорвался":b.grip(grip).branch()?"Зацеп за ветку":"Упор в дно")
                    +" · "+t(viewing().at(grip).name),136,base+20,17,GOLD,215);
        }
        button(STYLE,view.raft.drawn?t("Рисунок"):t("Эскиз"),22,h-424,152,44,view.raft.drawn);
        if(race.trip.active){
            button(TripPanel.LOG,t("День ")+race.trip.day+t("   ·   Журнал"),22,h-484,202,48,true);
            for(int i=0;i<6;i++){
                int id=viewing().seats[i];
                boolean off=race.trip.out(id);
                if(!off&&!race.trip.independent(i)&&!race.trip.pending(i))continue;
                double px=view.raft.headX[i],py=view.raft.headY[i]+view.zoom*.25+7;
                p.oval(px,py,6,6,INK,1);
                p.oval(px,py,4.5,4.5,off?0xff7f69:race.trip.pending(i)?GOLD:0x51edd1,1);
            }
        }
        double wy=h-367;
        p.box(22,wy,152,44,14,INK,.86);
        hit(CLIMATE,22,wy,152,44);
        Atmosphere.icon(p,view.weather,47,wy+22,29);
        boolean effort=showEffort();
        p.midFit(t(effort&&race.fleet.sky.hot()?"Жара":view.weather.label),116,wy+22,17,IVORY,102);
        if(effort){
            crewHud(race.fleet);
            crewPanel.draw(this,p,race,instrumentsBottom-8);
        }
        if(online==null&&race.fleet!=null&&!waiting&&!castingOff()&&!demo&&race.flash<=0&&
                !race.fleet.ashore(race.slot)&&!race.fleet.stops[race.slot].approaching()&&
                !race.fleet.night(race.slot)&&!race.fleet.orders[race.slot].enjoying)
            sprintPad();
        for(int group=6;group<=(demo||waiting?7:8);group++){
            double a=group==8?mid:group==6?139:w-139;
            p.box(a-115,18,230,64,18,INK,.87);
            p.mid(group==8?t("Все"):group==6?t("Левый борт"):t("Правый борт"),a,effort?61:55,22,IVORY);
            int n=group==8?6:3;
            for(int i=0;i<n;i++){
                int seatIndex=group==8?i:i*2+(group&1);
                double x=a+(i-(n-1)*.5)*(effort?34:22);
                int color=race.trip.active&&race.trip.out(viewing().seats[seatIndex])?0xff7f69:
                        b.rudder(seatIndex)?GOLD:b.planted(seatIndex)?0x5ddaff:b.busy(seatIndex)?GOLD:race.trip.pending(seatIndex)?0xff9f63:MINT;
                int state=effort?race.fleet.seatState(seatIndex):0;
                if(effort&&race.fleet.orders[race.slot].life(seatIndex).busy())p.oval(x,40,5,5,0xf5936f,1);
                else if(effort&&race.fleet.orders[race.slot].self(seatIndex))p.oval(x,40,5,5,0x51edd1,1);
                else if(state>=2)fatigueMark(state,x,40);
                // A pending command can coexist with a slow stroke. Keep its blade colour.
                if(online!=null&&online.awaiting(seatIndex))orderDots(x,27,GOLD);
                else if(state==1||state>=2&&race.fleet.waiting(seatIndex))orderDots(x,27,color);
                else p.rect(x-9,effort?25:29,18,4,color,1);
            }
        }
        rudderPad(true);
        rudderPad(false);
        for(StrokeGesture g:touch) if(g.target!=-1){
            for(int j=1;j<g.n;j++)p.line(g.x[j-1],g.y[j-1],g.x[j],g.y[j],6,GOLD,.95);
            for(int i=0;i<6;i++)if(Race.includes(g.target,i))
                p.oval(view.raft.headX[i],view.raft.headY[i]+29,5,5,GOLD,1);
            double a=g.x[g.n-1],v=g.y[g.n-1];
            p.oval(a,v,7,7,GOLD,1);
            String who=g.target<6?t(viewing().at(g.target).name):g.target==6?t("Левый борт"):g.target==7?t("Правый борт"):t("Все шестеро");
            if(g.rudderTap())who=t("Руль")+" · "+who;
            double label=Math.max(82,Math.min(w-82,a)),ly=v+75>h?v-50:v+50;
            p.box(label-79,ly-19,158,38,13,INK,.94);p.midFit(who,label,ly,19,GOLD,150);
        }
    }
    private void sprintPad(){
        double x=w-306;
        boolean shift=held(SHIFT_LEFT)||held(SHIFT_RIGHT);
        button(SPRINT,t("Рывок"),x+57,96,114,44,sprintFinger>=0?sprintMask==0:shift&&held(W)&&!held(Q)&&!held(E));
        sprintArrow(x,Fleet.BACK_PORT,-1,0,shift&&held(W)&&held(Q));
        sprintArrow(x+177,Fleet.BACK_BOTH,0,-1,shift&&held(S));
        sprintArrow(x+234,Fleet.BACK_STARBOARD,1,0,shift&&held(W)&&held(E));
    }
    private void sprintArrow(double x,int mask,int dx,int dy,boolean key){
        boolean active=sprintFinger>=0?sprintMask==mask:key;
        button(SPRINT-mask," ",x,96,51,44,active);
        int color=active?INK:IVORY;
        x+=25.5;
        p.line(x-10*dx,118-10*dy,x+10*dx,118+10*dy,3,color,1);
        for(int k=-1;k<=1;k+=2)p.line(x+10*dx,118+10*dy,x+dx+8*k*dy,118+dy-8*k*dx,3,color,1);
    }
    private void crewHud(Fleet f){
        MatchOrders q=f.orders[race.slot];
        ShoreStop stop=f.stops[race.slot];
        button(REPORT_CREW,t("Экипаж"),22,h-476,152,42,crewPanel.open());
        if(!waiting&&!stop.ashore()&&!f.night(race.slot)){
            button(DRIFT,t(q.enjoying?"Продолжить":"Дрейф"),22,h-528,152,42,q.enjoying);
            if(q.enjoying){
                p.box(w*.5-153,h-119,306,36,12,INK,.86);
                p.midFit(t("Наслаждаемся природой"),w*.5,h-101,18,MINT,280);
            }
        }
        int bank=stop.nearest(race);
        if(!waiting&&!f.night(race.slot)&&(stop.ashore()||stop.approaching()||bank!=0&&stop.available(race))){
            String buttonText=stop.ashore()?t("Отмена"):stop.approaching()?t("Отбой"):t("К берегу");
            button(SHORE,buttonText,22,h-580,152,42,stop.ashore()||stop.approaching());
            if(stop.ashore()){
                String tasks=stop.repairing()?t("Ремонт"):"";
                if(stop.eating())tasks+=(tasks.isEmpty()?"":" + ")+t("Обед");
                if(stop.drying())tasks+=(tasks.isEmpty()?"":" + ")+t("Сушка");
                p.box(22,h-528,152,42,12,INK,.9);
                p.midFit(tasks.isEmpty()?t("Привал"):tasks,98,h-507,18,MINT,143);
            }
            String help=stop.ashore()?time(stop.seconds()):
                    t(bank<0?"Слева":"Справа")+"  "+Math.max(0,(int)Math.ceil(stop.distance(race)))+t(" м");
            p.box(22,h-619,152,34,10,INK,.9);
            p.midFit(help,98,h-602,18,MINT,143);
            if(stop.approaching()&&!demo){
                p.box(w*.5-158,h-119,316,36,12,INK,.86);
                p.midFit(t("К зелёному плюсу · до 6 км/ч"),w*.5,h-101,18,GOLD,300);
            }
        }
        Brush brush=q.brush;
        if(f.night(race.slot)){
            p.box(w*.5-203,h-157,406,67,15,INK,.95);
            p.midFit(t("Ночёвка")+"  ·  "+t("День ")+(f.day[race.slot]+1)+"   "+time(f.tour.times[race.slot][f.day[race.slot]]/60.),w*.5,h-110,20,GOLD,382);
            p.midFit(t("Выход через ")+f.tour.remaining(race.slot)+t(" с"),w*.5,h-139,17,MINT,372);
        }else if(!waiting&&brush.distance()<Double.POSITIVE_INFINITY){
            String side=brush.side()==0?t("Всё русло"):t(brush.side()<0?"Слева":"Справа");
            button(DUCK,t("Расчёска!")+"   "+side+"   "+Math.max(0,(int)Math.ceil(brush.distance()))+t(" м")+"   X",w*.5-179,h-180,358,53,true);
        }else if(saveError)p.midFit(t("Сохранение недоступно"),w*.5,h-160,17,GOLD,338);
        else if(f.tour!=null&&f.tour.lastMeal(race))p.midFit(t("Последняя поляна для обеда"),w*.5,h-153,18,GOLD,390);
    }
    private final double[] miniX=new double[90],miniY=new double[90];
    private final double[] miniSand=new double[WaterFootprint.BANDS+1];

    private void map(){
        Boat b=race.boat;
        Flow f=race.river;
        double x=98,y=h-230,angle=f.direction(race.station);
        double sn=Math.sin(angle),cs=Math.cos(angle),lo=0,hi=0,bot=0,top=0;
        p.box(22,y-82,152,164,21,INK,.80);
        int n=race.next;
        TreeGap gap=n<race.gaps.length&&race.visible(n)?race.gaps[n]:null;
        int count=gap==null?86:90;
        for(int i=0;i<count;i++){
            double a,c;
            if(i<86){
                double s=race.station+i/2,d=(i&1)==0?f.left(s):f.right(s);
                a=f.east(d,s)-b.x;c=f.north(d,s)-b.y;
            }else{
                FallenTree t=i<88?gap.port:gap.starboard;
                boolean root=i==86||i==89;
                a=(root?t.rootX:t.tipX)-b.x;
                c=(root?t.rootY:t.tipY)-b.y;
            }
            double u=miniX[i]=a*cs-c*sn,v=miniY[i]=a*sn+c*cs;
            lo=Math.min(lo,u);hi=Math.max(hi,u);bot=Math.min(bot,v);top=Math.max(top,v);
        }
        double scale=Math.min(128/(hi-lo),134/(top-bot));
        x-=scale*(lo+hi)*.5;y-=scale*(bot+top)*.5;
        for(int i=0;i<count;i++){miniX[i]=x+scale*miniX[i];miniY[i]=y+scale*miniY[i];}
        for(int i=0;i<84;i+=2)
            p.quad(miniX[i],miniY[i],miniX[i+1],miniY[i+1],miniX[i+3],miniY[i+3],miniX[i+2],miniY[i+2],0x4d958e,1);
        if(race.journey()&&f instanceof GeoRiver&&((GeoRiver)f).onIlet(race.station+42)){
            GeoRiver geo=(GeoRiver)f;
            for(int i=0;i<84;i+=2){
                int nDry=geo.iletStrands(race.station+i/2,miniSand);
                double dx=miniX[i+1]-miniX[i],dy=miniY[i+1]-miniY[i];
                for(int j=0;j<nDry;j+=2){
                    double u=miniSand[j],v=miniSand[j+1];
                    p.line(miniX[i]+u*dx,miniY[i]+u*dy,miniX[i]+v*dx,miniY[i]+v*dy,
                            Math.max(1.2,scale*1.5),0xdcb179,1);
                }
            }
            for(IletBridge bridge:race.landmarks.bridges){
                int i=(int)Math.round(bridge.s-race.station)*2;
                if(i<0||i>84)continue;
                p.line(miniX[i],miniY[i],miniX[i+1],miniY[i+1],2,0xe6e2d4,.84);
                for(int j=0;j<2;j++){
                    double q=((j==0?bridge.lo:bridge.hi)-f.left(bridge.s))/f.width(bridge.s);
                    p.oval(miniX[i]+q*(miniX[i+1]-miniX[i]),miniY[i]+q*(miniY[i+1]-miniY[i]),3,3,INK,1);
                }
            }
        }
        if(gap!=null){
            for(int j=86;j<=88;j+=2){
                p.line(miniX[j],miniY[j],miniX[j+1],miniY[j+1],6,0x392924,1);
                p.line(miniX[j],miniY[j],miniX[j+1],miniY[j+1],3,0xd88e55,1);
            }
        }
        if(race.flood!=null)for(Flood.Piece m:race.flood.pieces){
            if(m.last<race.station||m.first>race.station+TreeGap.REACH)continue;
            FallenTree t=m.tree;
            double d=f.offset(t.x(.5),t.y(.5),m.s);
            if(!race.lineOfSight(d,m.s))continue;
            double a=t.rootX-b.x,c=t.rootY-b.y,u=t.tipX-b.x,v=t.tipY-b.y;
            p.line(x+scale*(a*cs-c*sn),y+scale*(a*sn+c*cs),x+scale*(u*cs-v*sn),y+scale*(u*sn+v*cs),
                3,m.saw?GOLD:0x59372b,1);
        }
        Fleet fleet=race.fleet;
        if(fleet!=null){
            if(fleet.withEffort){
                int site=fleet.stops[race.slot].nearest(race);
                int row=(int)Math.round(Math.abs(site)-f.origin()-race.station);
                if(site!=0&&row>=0&&row<=42){
                    int j=2*row+(site<0?0:1);
                    double u=miniX[j],v=miniY[j];
                    p.oval(u,v,7,7,INK,1);
                    p.line(u-4,v,u+4,v,2.6,MINT,1);p.line(u,v-4,u,v+4,2.6,MINT,1);
                }
            }
            for(int i=0;i<fleet.races.length;i++){
                if(i==race.slot)continue;
                Race other=fleet.races[i];
                if(other.done&&!fleet.moored(i))continue;
                double dx=other.boat.x-b.x,dy=other.boat.y-b.y;
                double a=x+scale*(dx*cs-dy*sn),c=y+scale*(dx*sn+dy*cs);
                if(a<29||a>167||c<h-305||c>h-155)continue;
                p.oval(a,c,5,5,INK,1);
                p.oval(a,c,3.7,3.7,fleet.moored(i)?0x99856c:fleet.crews[i].outfit(0).jacket.colour,1);
            }
            for(int i=fleet.first;i<fleet.limit;i++)if(fleet.target(race.slot,i)){
                int row=(int)Math.round(RouteSites.at(i)-f.origin()-race.station);
                if(row<0||row>42)continue;
                int j=row*2+(RouteSites.side(i)>0?1:0);
                p.oval(miniX[j],miniY[j],4,4,GOLD,1);
            }
        }
        p.line(x,y,x+13*Math.sin(b.yaw-angle),y+13*Math.cos(b.yaw-angle),4,IVORY,1);
        p.oval(x,y,5,5,IVORY,1);
    }
    private void endScreen(){
        double x=w*.5,y=h*.5;
        p.rect(0,0,w,h,0x092326,.56);
        if(page==Page.PAUSE){
            p.box(x-287,y-319,574,638,32,INK,.97);
            p.midFit(t(online==null?"Пауза":"Гонка продолжается"),x,y+276,40,IVORY,518);
            languageBar(x-211,y+208);
            helmBar(x-211,y+140,422);
            button(RESUME,t("Продолжить"),x-211,y+61,422,66,true);
            button(HELP,t("Как грести"),x-211,y-11,204,58,false);
            button(MIC,t("Голос"),x+7,y-11,204,58,false);
            button(RESCUE,race.fleet!=null?t("Возврат на струю"):race.mill!=null?t("Завершить попытку"):t("Вернуться на струю   +20 с"),x-211,y-83,422,58,false);
            if(race.fleet!=null&&online==null){
                button(RESET,t("Начать заново"),x-211,y-155,182,58,false);
                button(MULTI,t("Настроить гонку"),x-17,y-155,228,58,false);
            }else button(RESET,online!=null?t("С ботами"):race.mill!=null?t("Повторить со стоянки"):t("Начать заново"),x-211,y-155,422,58,false);
            button(HOME,t("В меню"),x-211,y-227,204,58,false);
            button(AUDIO,audible?t("Звук вкл."):t("Звук выкл."),x+7,y-227,204,58,false);
            if(race.fleet!=null)button(BOARD,t("Карта гонки"),x-211,y-289,422,45,false);
            else button(ATLAS,t("Атлас здесь   ·   ")+StageBrief.km(race.river.origin()+race.station)+t(" км"),x-211,y-289,422,45,false);
        } else if(race.fleet!=null){
            Fleet f=race.fleet;
            int rank=f.rank(race.slot);
            p.box(x-287,y-286,574,572,32,INK,.97);
            p.midFit(t(f.tour==null?Fleet.TITLES[f.mode]:"Три дня на Юшуте"),x,y+216,38,IVORY,535);
            p.midFit(rank==0?t("Все стоянки позади"):t("Место")+"  "+rank+" / "+f.races.length,x,y+130,49,GOLD,523);
            boolean pending=f.tour!=null&&!f.tour.settled(race.slot);
            String result=f.landing()?(rank==0?"Попробуй ещё раз":"Зачалились"):f.mode==Fleet.BUS||f.mode==Fleet.RIVER?
                    (rank==1?"Первый ряд в автобусе":"Ряд в автобусе"):"Антистапель";
            p.midFit(pending?t("Предварительное место"):t(result)+((f.mode==Fleet.BUS||f.mode==Fleet.RIVER)&&rank>1?"  "+rank:""),x,y+57,26,MINT,520);
            p.mid(time(f.tour==null?race.time:f.tour.score(race.slot)/60.),x,y+9,25,IVORY);
            button(BOARD,t("Карта гонки"),x-211,y-99,422,60,true);
            button(MULTI,t("Настроить гонку"),x-211,y-172,422,56,false);
            button(HOME,t("В меню"),x-211,y-243,422,56,false);
        } else {
            p.box(x-287,y-286,574,572,32,INK,.97);
            p.midFit(race.trip.active?t("Антистапель · три дня сплава"):race.journey()?t("Антистапель · мост А-295"):t("Антистапель"),x,y+210,44,IVORY,544);
            p.mid(time(race.time+race.penalty()),x,y+121,69,GOLD);
            p.mid(t("Время ")+time(race.time)+t("    ·    Штраф ")+race.penalty()+t(" с"),x,y+51,24,IVORY);
            p.midFit(t("Завалы ")+race.treeContacts+t("   ·   Берег ")+race.boat.contacts+t("   ·   Чисто ")+race.hits,x,y+4,22,MINT,544);
            p.mid(race.partial()?t("ТРЕНИРОВКА")+"   ·   "+t("Вне зачёта"):
                assisted?t("Демонстрация вне зачёта"):t("Лучшее время   ")+time(record),x,y-55,24,IVORY);
            button(PLAY,t("Ещё раз"),x-211,y-154,422,64,true);
            button(HOME,t("В меню"),x-211,y-231,422,58,false);
        }
    }
    @Override public void pause(){
        tripVoice=false;
        if(page==Page.RUN) to(Page.PAUSE);
        if(voice!=null) voice.stop();
    }
    @Override public void dispose(){
        if(page==Page.RUN)saveRace();
        closeConnection();
        voice.dispose();sounds.dispose();view.dispose();p.dispose();
    }
}
