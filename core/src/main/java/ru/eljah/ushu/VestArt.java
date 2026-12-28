package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;

/** Register the ten painted drawings on the same spine before mixing their colours. */
final class VestArt {
    // Rows run from the hood through the armholes and belts to the hem.
    // Per row: y, left contour, rotating seam (zip on the front), right contour.
    // Coordinates include a transparent margin. y is relative to the atlas row.
    static final int[][] MARKS={
        {  5,125,214,303,  80, 89,214,338, 142, 73,214,354, 206, 95,214,332,
         270, 87,214,339, 319, 95,214,332, 381,100,214,327},
        {  3,531,683,733,  80,488,668,728, 142,471,682,756, 206,500,672,744,
         270,504,669,735, 319,509,669,733, 381,520,661,721},
        {  3,893,1060,1099, 80,863,1066,1099, 142,850,1076,1115, 206,889,1090,1122,
         270,887,1083,1112, 319,887,1073,1107, 381,902,1061,1094},
        {  3,1258,1414,1480, 80,1230,1440,1498, 142,1227,1446,1513, 206,1265,1458,1512,
         270,1263,1463,1500, 319,1266,1458,1499, 381,1282,1445,1480},
        {  3,1665,1763,1861, 80,1631,1763,1894, 142,1609,1763,1915, 206,1631,1763,1894,
         270,1633,1763,1894, 319,1639,1763,1887, 381,1650,1763,1877},
        {  5,120,214,308,  80, 74,214,350, 142, 64,214,360, 206, 91,214,334,
         270, 85,214,344, 319, 85,214,344, 381, 99,214,328},
        {  3,544,701,755,  80,488,693,758, 142,492,691,771, 206,496,677,758,
         270,463,644,709, 319,466,643,709, 381,485,643,706},
        {  5,909,1079,1130, 80,867,1102,1144, 142,866,1092,1132, 206,875,1099,1129,
         270,837,1055,1090, 319,839,1023,1056, 381,856,1016,1045},
        {  3,1261,1437,1500, 80,1242,1477,1526, 142,1239,1484,1540, 206,1258,1475,1527,
         270,1227,1421,1483, 319,1236,1408,1470, 381,1259,1402,1445},
        {  6,1675,1775,1875, 80,1635,1775,1915, 142,1610,1775,1940, 206,1626,1775,1925,
         270,1640,1775,1911, 319,1650,1775,1901, 381,1660,1775,1890}
    };
    private static final double[] HEIGHT={0,.205,.37,.54,.705,.84,1};
    private static final double[] WIDTH={.339,.455,.527,.448,.432,.418,.369};
    private static final int ROWS=HEIGHT.length;
    private final Texture sheet=Paint.texture("laysan-vest.png");
    private final ShaderProgram shader=new ShaderProgram(Gdx.files.internal("assets/vest.vert"),
                                                        Gdx.files.internal("assets/vest.frag"));
    private final float[] vertices=new float[ROWS*3*5],u=new float[ROWS*3*4],v=new float[ROWS*4];
    private final short[] indices=new short[(ROWS-1)*12];

    VestArt(){
        if(!shader.isCompiled())throw new IllegalStateException(shader.getLog());
        int n=0;
        for(int r=0;r<ROWS-1;r++)for(int c=0;c<2;c++){
            short a=(short)(3*r+c);
            indices[n++]=a;indices[n++]=(short)(a+3);indices[n++]=(short)(a+1);
            indices[n++]=(short)(a+1);indices[n++]=(short)(a+3);indices[n++]=(short)(a+4);
        }
    }
    void dispose(){sheet.dispose();shader.dispose();}

    private void source(int slot,int index,boolean flip){
        int[] m=MARKS[index];
        for(int r=0;r<ROWS;r++){
            v[4*r+slot]=(float)(m[4*r]+(index>=5?396:0))/sheet.getHeight();
            for(int c=0;c<3;c++)
                u[4*(3*r+c)+slot]=(float)m[4*r+1+(flip?2-c:c)]/sheet.getWidth();
        }
    }
    // A continuous silhouette even at a shared face/back key. Only the
    // inside column moves horizontally, carrying the zip around the ribs.
    static double offset(int row,int col,double sine){
        double w=WIDTH[row]*(1-(row==2?.105:.055)*sine*sine);
        return .5*w*(col==1?.745*sine:col-1);
    }
    void draw(Paint p,RowPose pose,Outfit.Item jacket,double x,double y,double scale,double yaw,double roll,
              double stretch,double depth,double slope){
        double f=Illustration.folded(yaw,4),sine=Math.sin(yaw);
        int a=Math.min(3,(int)f);
        boolean left=sine<0;
        source(0,a,left&&a!=0);source(1,a+1,left&&a!=3);
        source(2,a+5,left&&a!=0);source(3,a+6,left&&a!=3);
        double cs=Math.cos(roll)*scale,sn=Math.sin(roll)*scale;
        for(int r=0;r<ROWS;r++){
            double t=1-2*HEIGHT[r],dy=.305*stretch*t;
            float z=DepthInk.packed(depth+.77*slope*t);
            for(int c=0;c<3;c++){
                // The hood and hem widen with the cut, the belt stays fitted.
                double dx=offset(r,c,sine)*(r==0||r>=5?jacket.fit:1);
                int i=3*r+c;
                vertices[i*5]=(float)(x+cs*dx-sn*dy);
                vertices[i*5+1]=(float)(y+sn*dx+cs*dy);
                vertices[i*5+2]=z;
                vertices[i*5+3]=i;
                vertices[i*5+4]=r;
            }
        }
        p.batch.setShader(shader);
        Illustration.colour(shader,"fabric",jacket.colour);
        Illustration.colour(shader,"flotation",jacket.vest);
        Illustration.colour(shader,"trim",jacket.trim);
        shader.setUniformf("cut",jacket.style);
        shader.setUniform4fv("atlasU[0]",u,0,u.length);
        shader.setUniform4fv("atlasV[0]",v,0,v.length);
        shader.setUniformf("weights",(float)Illustration.smooth(f-a),(float)Illustration.smooth(pose.power));
        p.batch.draw(sheet,vertices,0,vertices.length,indices,0,indices.length);
        p.batch.setShader(null);
    }
}
