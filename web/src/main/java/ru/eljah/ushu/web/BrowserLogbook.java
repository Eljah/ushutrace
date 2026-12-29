package ru.eljah.ushu.web;
import ru.eljah.ushu.UshuGame;

/** Keep account credentials out of GWT. The browser submits only game events. */
final class BrowserLogbook implements UshuGame.Profile {
    public native boolean ready() /*-{ return !!$wnd.ushuProfile; }-*/;
    public native void show() /*-{ $wnd.ushuProfile.show(); }-*/;
    public native boolean signedIn() /*-{ return $wnd.ushuProfile.signedIn(); }-*/;
    public native int checkpoint() /*-{ return $wnd.ushuProfile.checkpoint(); }-*/;
    public native int best(String key) /*-{ return $wnd.ushuProfile.best(key); }-*/;
    public native void write(int metres,String mission,String key,int millis) /*-{
        $wnd.ushuProfile.save(metres,mission,key,millis);
    }-*/;
}
