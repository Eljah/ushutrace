"""Install the probe in the temporary source tree created by run.sh."""
from pathlib import Path

src = Path("core/src/main/java/ru/eljah/ushu")


def omit(file, *terms):
    path = Path(file)
    lines = path.read_text(encoding="utf-8").splitlines(keepends=True)
    path.write_text("".join(line for line in lines if not any(t in line for t in terms)), encoding="utf-8")


def replace_method(file, signature, replacement):
    path = src / file
    data = path.read_text(encoding="utf-8")
    if data.count(signature) != 1:
        raise RuntimeError(f"Check probe against {file}: expected one {signature}")
    start = data.index(signature)
    end = data.index("\n    }", start) + len("\n    }")
    path.write_text(data[:start] + replacement + data[end:], encoding="utf-8")


# The comparison page does not load the external basin simulation.
omit("pom.xml", "<module>desktop</module>", "<module>hydro</module>")
omit("web/pom.xml", "ushutrace-hydro", "target/site/atlas")

# Two panels at identical zoom, without the hull, head, legs or paddle.
# Keep paintedTorso() intact so the test sees the production draw order.
replace_method("Raft.java", "    void draw(boolean studio){", """
    boolean qaSleeves;
    double qaTwist(){return art.poses[1].twist;}
    void draw(boolean studio){
        if(painting==null)painting=new Illustration(this,p);
        RowPose r=art.poses[1];
        ink.begin();
        if(qaSleeves){
            paintedTorso(r,b.yaw-view.yaw);
            qaPoint(r.hip);qaPoint(r.neck);
            qaPoint(r.in.root);qaPoint(r.in.elbow);
            qaPoint(r.out.root);qaPoint(r.out.elbow);
        }else torso(r,0,b.yaw-view.yaw);
        ink.end();
    }
    void qaPoint(RowPose.Point a){
        qaJoint(x(a.x,a.y,a.z),y(a.x,a.y,a.z));
    }
    static native void qaJoint(double x,double y) /*-{
        $wnd.illustrationQA.joints.push([x,y]);
    }-*/;""")

replace_method("Comparison.java", "    void render(UshuGame g,Paint p,RiverView v){", """
    int degree;
    static native void qaCapture(int angle) /*-{
        $wnd.illustrationQA.capture(angle);
    }-*/;
    void render(UshuGame g,Paint p,RiverView v){
        if(degree>360)return;
        if(!prepared){t=v.raft.pose(phase,reverse);prepared=true;}
        v.now=t;
        // Measure effective alpha, keeping RGB blending and depth testing unchanged.
        Gdx.gl.glClearColor(0,0,0,0);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        p.batch.setBlendFunctionSeparate(GL20.GL_SRC_ALPHA,GL20.GL_ONE_MINUS_SRC_ALPHA,
            GL20.GL_ONE,GL20.GL_ONE_MINUS_SRC_ALPHA);
        double yaw=Math.toRadians(degree)-v.raft.qaTwist();
        v.raft.qaSleeves=false;
        v.compare(yaw,1,true,true,320,360,614,451);
        v.raft.qaSleeves=true;
        v.compare(yaw,1,true,true,960,360,614,451);
        p.batch.flush();
        qaCapture(degree++);
    }""")
