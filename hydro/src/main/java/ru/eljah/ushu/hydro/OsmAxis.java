package ru.eljah.ushu.hydro;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

/** Extract the directed main_stream of the Yushut relation without joining nearby meanders. */
public final class OsmAxis {
    public static final String URL = "https://api.openstreetmap.org/api/0.6/relation/2101865/full";
    private static final String CODE = "08010400712112100001883";

    private record Point(long id, double lat, double lon) {}

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("OsmAxis [--download|relation.osm|relation.osm.gz] directory");
        Path output = Files.createDirectories(Path.of(args[1]));
        byte[] source;
        if (args[0].equals("--download")) {
            var request = HttpRequest.newBuilder(URI.create(URL))
                    .header("User-Agent", "UshutRace/1.0 (https://github.com/Eljah/ushutrace)").build();
            var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) throw new IOException("OSM HTTP " + response.statusCode());
            source = response.body();
        } else {
            try (InputStream in = Files.newInputStream(Path.of(args[0]));
                 InputStream content = args[0].endsWith(".gz") ? new GZIPInputStream(in) : in) {
                source = content.readAllBytes();
            }
        }
        // Keep only cartographic data and revision metadata. Do not distribute account details.
        source = new String(source, StandardCharsets.UTF_8)
                .replaceAll(" (?:user|uid)=\"[^\"]*\"", "").getBytes(StandardCharsets.UTF_8);
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        Document doc = factory.newDocumentBuilder().parse(new ByteArrayInputStream(source));
        Element relation = elements(doc.getDocumentElement(), "relation").stream()
                .filter(e -> "2101865".equals(e.getAttribute("id"))).findFirst().orElseThrow();
        if (!CODE.equals(tag(relation,"gvr:code")) || !"river".equals(tag(relation,"waterway")))
            throw new IOException("Unexpected river");
        Map<Long,Point> nodes = new HashMap<>();
        for (var e : elements(doc.getDocumentElement(),"node")) {
            long id=number(e,"id");
            nodes.put(id,new Point(id,Double.parseDouble(e.getAttribute("lat")),Double.parseDouble(e.getAttribute("lon"))));
        }
        Map<Long,Element> ways=new HashMap<>();
        for (var w : elements(doc.getDocumentElement(),"way")) ways.put(number(w,"id"),w);
        var seen = new HashSet<Long>();
        var csv=new StringBuilder("id,lat,lon,way,dist_m\n");
        Point prev=null;
        int count=0;
        double distance=0,maxStep=0;
        for(var member:elements(relation,"member")) {
            if (!"way".equals(member.getAttribute("type")) || !"main_stream".equals(member.getAttribute("role"))) continue;
            long wayId=number(member,"ref");
            var way=ways.get(wayId);
            if (way==null || !"river".equals(tag(way,"waterway"))) throw new IOException("Missing river way "+wayId);
            var points=elements(way,"nd");
            if(points.size()<2)throw new IOException("Short way "+wayId);
            if(prev!=null && prev.id!=number(points.get(0),"ref"))
                throw new IOException("Unconnected or reversed OSM way "+wayId+" after node "+prev.id);
            for(int i=prev==null?0:1;i<points.size();i++){
                long id=number(points.get(i),"ref");
                Point pt=nodes.get(id);
                if(pt==null||!seen.add(id)) throw new IOException("Missing or repeated node "+id);
                if(prev!=null) {
                    double step=metres(prev,pt);
                    if(!(step>0))throw new IOException("Zero-length segment at "+id);
                    distance+=step;
                    maxStep=Math.max(maxStep,step);
                }
                csv.append(String.format(Locale.ROOT,"%d,%.7f,%.7f,%d,%.3f\n",pt.id,pt.lat,pt.lon,wayId,distance));
                prev=pt;
            }
            count++;
        }
        if(prev==null||distance<90000||distance>150000||Math.abs(prev.lat-56.1581573)>.005||Math.abs(prev.lon-48.4034013)>.005)
            throw new IOException("Unexpected length, direction or mouth");
        Files.writeString(output.resolve("osm.csv"),csv);
        try (var out=new GZIPOutputStream(Files.newOutputStream(output.resolve("osm-2101865.osm.gz")))) {
            out.write(source);
        }
        System.out.printf(Locale.ROOT,"Relation 2101865 v%s, %d ways, %d points, %.3f m, longest segment %.2f m%n",
                relation.getAttribute("version"),count,seen.size(),distance,maxStep);
    }

    private static List<Element> elements(Element parent,String name) {
        List<Element> items=new ArrayList<>();
        for(Node n=parent.getFirstChild();n!=null;n=n.getNextSibling())
            if(name.equals(n.getNodeName())&&n instanceof Element e)items.add(e);
        return items;
    }

    private static String tag(Element element,String key) {
        for(var t:elements(element,"tag"))if(key.equals(t.getAttribute("k")))return t.getAttribute("v");
        return "";
    }

    private static long number(Element e,String key) { return Long.parseLong(e.getAttribute(key)); }

    /** Short-segment distance on the WGS84 ellipsoid with radii at the midpoint. */
    private static double metres(Point a,Point b) {
        double lat=Math.toRadians((a.lat+b.lat)/2),s=Math.sin(lat),e2=0.0066943799901413165;
        double w=1-e2*s*s,n=6378137/Math.sqrt(w),m=n*(1-e2)/w;
        return Math.hypot(Math.toRadians(b.lat-a.lat)*m,Math.toRadians(b.lon-a.lon)*n*Math.cos(lat));
    }
}
