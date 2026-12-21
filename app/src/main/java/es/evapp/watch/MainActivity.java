package es.evapp.watch;

import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.DoubleBuffer;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** EvAPP: native Android views on Wear OS. No WebView or external browser. */
public class MainActivity extends Activity {
    private static final int BG=0xff071019, CARD=0xff142332, STROKE=0xff355063,
        TEXT=0xffeef5ff, MUTED=0xffa9bfd1, GREEN=0xff76e8bd, RED=0xffff9292;
    private static final int LOCATION_REQUEST=41;
    private final ExecutorService workers=Executors.newFixedThreadPool(2);
    private SharedPreferences prefs;
    private ScrollView scroll;
    private LinearLayout content;
    private int screenGeneration=0;
    private String currentPage="Inicio";
    private Runnable pendingLocation;
    private volatile Location cachedLocation;
    private volatile Renpa renpa;
    private int dp(float d){return (int)(d*getResources().getDisplayMetrics().density+0.5f);}
    private static String num(double x,int digits){return Double.isFinite(x)?String.format(Locale.US,"%."+digits+"f",x):"Sin datos";}
    private static String textValue(JSONObject obj,String key){Object v=obj.opt(key);return v==null||v==JSONObject.NULL?"Sin datos":String.valueOf(v);}
    private static String norm(String x){return Normalizer.normalize(x==null?"":x,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).trim();}
    private static String enc(String x){return Uri.encode(x);}
    private GradientDrawable shape(int color,int edge,int radius){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));if(edge!=0)g.setStroke(dp(1),edge);return g;
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        prefs=getSharedPreferences("evapp_native",MODE_PRIVATE);
        home();
    }
    @Override protected void onDestroy(){workers.shutdownNow();super.onDestroy();}
    @Override public void onBackPressed(){if(!"Inicio".equals(currentPage))home();else super.onBackPressed();}
    private void start(String title){
        screenGeneration++;currentPage=title;
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);
        scroll.setVerticalScrollBarEnabled(false);
        content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        int width=getResources().getDisplayMetrics().widthPixels;
        int inset=dp(18);
        content.setPadding(inset,dp(22),inset,dp(26));content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setFocusableInTouchMode(true);scroll.addView(content,new ScrollView.LayoutParams(-1,-2));setContentView(scroll);content.requestFocus();
        if(!"Inicio".equals(title)){button("‹ Inicio",this::home);heading(title);}
    }
    private TextView label(String t,float size,int color){
        TextView v=new TextView(this);v.setText(t);v.setTextColor(color);v.setTextSize(size);v.setGravity(Gravity.CENTER);
        v.setIncludeFontPadding(true);return v;
    }
    private void heading(String t){TextView v=label(t,19,accent(currentPage));v.setTypeface(null,Typeface.BOLD);add(v,4);}
    private void note(String t){add(label(t,11,MUTED),4);}
    private void add(View v,int margin){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(margin),0,dp(margin));content.addView(v,lp);
    }
    private Button makeButton(String name,Runnable task){
        Button b=new Button(this);b.setText(name);b.setAllCaps(false);b.setTextColor(accent(name));b.setTextSize(16);
        b.setMinHeight(dp(43));b.setMinimumHeight(dp(43));b.setMinWidth(0);b.setMinimumWidth(0);
        b.setPadding(dp(6),dp(6),dp(6),dp(6));b.setGravity(Gravity.CENTER);
        b.setBackground(shape(CARD,STROKE,13));b.setOnClickListener(v->task.run());return b;
    }
    private void button(String t,Runnable r){add(makeButton(t,r),3);}
    private void pair(String a,Runnable ra,String b,Runnable rb){
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams p1=new LinearLayout.LayoutParams(0,-2,1);p1.setMargins(0,0,dp(3),0);
        LinearLayout.LayoutParams p2=new LinearLayout.LayoutParams(0,-2,1);p2.setMargins(dp(3),0,0,0);
        row.addView(makeButton(a,ra),p1);row.addView(makeButton(b,rb),p2);add(row,3);
    }
    private void card(String name,String value){card(name,value,GREEN);}
    private void card(String name,String value,int color){
        LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);c.setPadding(dp(10),dp(8),dp(10),dp(8));
        c.setBackground(shape(CARD,0,12));
        TextView nameView=label(name,12,MUTED);nameView.setGravity(Gravity.START);
        TextView valueView=label(value,15,color);valueView.setGravity(Gravity.START);valueView.setTypeface(null,Typeface.BOLD);
        c.addView(nameView);c.addView(valueView);add(c,4);
    }
    private EditText input(String hint,String value,int type){
        EditText e=new EditText(this);e.setSingleLine(true);e.setTextColor(TEXT);e.setHintTextColor(MUTED);e.setTextSize(16);
        e.setHint(hint);e.setContentDescription(hint);e.setText(value);e.setInputType(type);e.setPadding(dp(8),dp(8),dp(8),dp(8));
        e.setBackground(shape(CARD,STROKE,10));add(e,3);return e;
    }
    private void hideKeyboard(){
        View v=getCurrentFocus();if(v!=null){((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(v.getWindowToken(),0);v.clearFocus();}
    }
    private void home(){
        start("Inicio");heading(new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new java.util.Date()));
        heading("EvAPP");
        note("Tu espacio personal");
        pair("Gimnasio",this::gym,"Recetario",this::recipes);
        pair("Eva comiendo",this::album,"Flora",this::flora);
        pair("Senderismo",this::hiking,"Wrapped",this::wrapped);
        pair("Mercados",this::markets,"Tiempo",this::weather);
        pair("Calidad ambiental",this::air,"Explorar",this::explore);
        pair("RENPA",this::nature,"Polen",this::pollen);
        pair("Sensores",this::stations,"K-pop",this::kpop);
        button("Ajustes",this::settings);
        note("Desliza para ver todas las opciones.");
    }

    private int accent(String s){
        if(s.contains("Gimnasio"))return 0xffff9292;
        if(s.contains("Recetario"))return 0xffffc46c;
        if(s.contains("Eva comiendo")||s.contains("Wrapped"))return 0xfff69cdb;
        if(s.contains("Flora")||s.contains("Senderismo"))return 0xffa8d88a;
        if(s.contains("RENPA"))return 0xff71d9a1;
        if(s.contains("Tiempo"))return 0xff7dbdff;
        if(s.contains("ambiental")||s.contains("Aire"))return 0xff52d8d1;
        if(s.contains("Polen"))return 0xffffc46c;
        if(s.contains("Explorar")||s.contains("GPS"))return 0xffc1a0ff;
        if(s.contains("Mercados")||s.contains("Stonks"))return 0xffff9a76;
        if(s.contains("K-pop")||s.contains("ILLIT"))return 0xfff69cdb;
        return TEXT;
    }
    private final String[] songs={"ILLIT - Magnetic","ILLIT - Lucky Girl Syndrome","TWICE - Feel Special","BLACKPINK - Lovesick Girls","aespa - Supernova","IVE - LOVE DIVE","LE SSERAFIM - ANTIFRAGILE","NMIXX - DASH","ITZY - WANNABE","Red Velvet - Psycho","STAYC - ASAP","BABYMONSTER - SHEESH","Girls' Generation - Gee","KISS OF LIFE - Midas Touch"};
    private void external(String url){try{startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){note("No hay una aplicación compatible para abrir el enlace.");}}
    private void kpop(){start("K-pop");button("Song Roulette",()->{String s=songs[new java.util.Random().nextInt(songs.length)];start("K-pop · Roulette");card("Canción",s,accent("K-pop"));button("Escuchar",()->external("https://www.youtube.com/results?search_query="+enc(s)));button("Otra canción",this::kpop);});
        button("Hora de Seúl",()->{start("K-pop · Seúl");SimpleDateFormat f=new SimpleDateFormat("HH:mm · dd/MM",Locale.getDefault());f.setTimeZone(java.util.TimeZone.getTimeZone("Asia/Seoul"));card("Seúl",f.format(new java.util.Date()),accent("K-pop"));});
        button("Girl Groups",()->{start("K-pop · Girl Groups");for(String s:songs){String g=s.split(" - ")[0];button(g,()->external("https://www.youtube.com/results?search_query="+enc(g)));}});
        button("Comebacks",()->{start("K-pop · Comebacks");note("Sin calendario confirmado integrado.");button("Consultar novedades",()->external("https://www.youtube.com/results?search_query=kpop+girl+group+comeback"));});
        button("Playlists",()->external("https://open.spotify.com/search/K-pop%20girl%20groups"));
        button("Lightstick",()->{start("K-pop · Lightstick");for(int c:new int[]{0xfff69cdb,0xffc1a0ff,0xff7dbdff,0xff71d9a1,0xffffffff}){Button b=makeButton("Color",()->{scroll.setBackgroundColor(c);});b.setBackgroundColor(c);b.setTextColor(BG);add(b,3);}});
        button("Rincón ILLIT",()->{start("ILLIT ♡");card("Wonhee ♡","Bias oficial",accent("K-pop"));card("ILLIT","Yunah · Minju · Moka · Wonhee · Iroha");button("Vídeos oficiales",()->external("https://www.youtube.com/@ILLIT_official"));button("Música",()->external("https://open.spotify.com/search/ILLIT"));});
    }

    private JSONArray records(String key){try{return new JSONArray(prefs.getString("records_"+key,"[]"));}catch(Exception e){return new JSONArray();}}
    private String today(){return new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(new java.util.Date());}
    private void saveRecord(String key,JSONObject obj){JSONArray a=records(key);a.put(obj);prefs.edit().putString("records_"+key,a.toString()).commit();}
    private JSONObject record(String... fields){JSONObject o=new JSONObject();try{for(int i=0;i<fields.length;i+=2)o.put(fields[i],fields[i+1]);}catch(Exception e){throw new IllegalArgumentException(e);}return o;}
    private String field(EditText e){return e.getText().toString().trim();}
    private void history(String key,Runnable refresh){JSONArray a=records(key);for(int i=a.length()-1;i>=0;i--){JSONObject o=a.optJSONObject(i);if(o==null)continue;final int index=i;card(o.optString("date")+" · "+o.optString("name"),o.optString("detail"),accent(currentPage));String photo=o.optString("photo");if(!photo.isEmpty()){android.widget.ImageView image=new android.widget.ImageView(this);try{image.setImageURI(Uri.parse(photo));image.setAdjustViewBounds(true);image.setMaxHeight(dp(240));add(image,4);}catch(Exception ignored){}}button("Eliminar registro",()->new android.app.AlertDialog.Builder(this).setMessage("¿Eliminar este registro?").setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",(d,w)->{JSONArray b=records(key);b.remove(index);prefs.edit().putString("records_"+key,b.toString()).commit();refresh.run();}).show());}}
    private void formRecord(String title,String key,String nameHint,String detailHint,Runnable refresh){start(title);EditText date=input("Fecha AAAA-MM-DD",today(),1),name=input(nameHint,"",1),detail=input(detailHint,"",1);button("Guardar registro",()->{if(field(name).isEmpty()||!field(date).matches("\\d{4}-\\d{2}-\\d{2}")){note("Introduce nombre y fecha válida.");return;}saveRecord(key,record("date",field(date),"name",field(name),"detail",field(detail)));refresh.run();});}
    private void gym(){start("Gimnasio");button("Registrar ejercicio",()->{start("Gimnasio · ejercicio");EditText date=input("Fecha AAAA-MM-DD",today(),1),name=input("Ejercicio","",1),sets=input("Series","",2),reps=input("Repeticiones","",2),weight=input("Peso kg","",8194);button("Guardar ejercicio",()->{try{if(field(name).isEmpty()||Integer.parseInt(field(sets))<=0||Integer.parseInt(field(reps))<=0||Double.parseDouble(field(weight))<0||!field(date).matches("\\d{4}-\\d{2}-\\d{2}"))throw new Exception();saveRecord("gym",record("date",field(date),"name",field(name),"detail",field(sets)+" × "+field(reps)+" · "+field(weight)+" kg","weight",field(weight)));gym();}catch(Exception e){note("Revisa los campos.");}});});button("Calendario",this::gymCalendar);history("gym",this::gym);}
    private void gymCalendar(){start("Gimnasio · calendario");java.util.TreeSet<String> days=new java.util.TreeSet<>(Collections.reverseOrder());JSONArray a=records("gym");for(int i=0;i<a.length();i++)days.add(a.optJSONObject(i).optString("date"));card("Días registrados",String.valueOf(days.size()));for(String day:days)card(day,"Entrenamiento registrado");}
    private void recipes(){start("Recetario");button("Nueva receta",()->formRecord("Recetario · nueva","recipes","Nombre de receta","Ingredientes y pasos",this::recipes));button("Receta aleatoria",()->{JSONArray a=records("recipes");if(a.length()==0){note("Añade una receta primero.");return;}JSONObject o=a.optJSONObject(new java.util.Random().nextInt(a.length()));card(o.optString("name"),o.optString("detail"));});history("recipes",this::recipes);}
    private String photoUri=""; private EditText photoName,photoDetail;
    private void album(){start("Eva comiendo");button("Añadir recuerdo",()->{start("Eva comiendo · nuevo");photoUri="";photoName=input("Plato","",1);photoDetail=input("Lugar y notas","",1);button("Elegir fotografía",()->{android.content.Intent i=new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);i.setType("image/*");i.addCategory(android.content.Intent.CATEGORY_OPENABLE);i.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION|android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);startActivityForResult(i,77);});button("Guardar recuerdo",()->{if(field(photoName).isEmpty()){note("Introduce el plato.");return;}saveRecord("album",record("date",today(),"name",field(photoName),"detail",field(photoDetail),"photo",photoUri));album();});});history("album",this::album);}
    @Override protected void onActivityResult(int request,int result,android.content.Intent data){super.onActivityResult(request,result,data);if(request==77&&result==RESULT_OK&&data!=null&&data.getData()!=null){try{getContentResolver().takePersistableUriPermission(data.getData(),android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);photoUri=data.getData().toString();note("Fotografía seleccionada");}catch(Exception e){note("No se pudo conservar el acceso a la foto.");}}}
    private void flora(){start("Flora");button("Nueva observación",()->formRecord("Flora · observación","flora","Nombre de especie","Lugar y notas",this::flora));button("Identificar en Pl@ntNet",()->external("https://identify.plantnet.org/"));note("Identificación externa; catálogo local de observaciones.");history("flora",this::flora);}
    private void hiking(){start("Senderismo");button("Registrar ruta",()->formRecord("Senderismo · ruta","hiking","Nombre de ruta","Distancia, desnivel y notas",this::hiking));button("Consultar GPS",this::explore);button("Consultar RENPA",this::nature);history("hiking",this::hiking);}
    private void wrapped(){start("EvAPP Wrapped");String year=today().substring(0,4);heading(year);for(String[] item:new String[][]{{"album","Eva comiendo · recuerdos"},{"recipes","Recetas guardadas"},{"gym","Ejercicios registrados"},{"hiking","Rutas registradas"},{"flora","Observaciones botánicas"}}){JSONArray a=records(item[0]);int count=0;Map<String,Integer> names=new HashMap<>();for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o.optString("date").startsWith(year)){count++;String name=o.optString("name");names.put(name,names.getOrDefault(name,0)+1);}}card(item[1],String.valueOf(count),accent(item[1]));if(!names.isEmpty()){String top=Collections.max(names.entrySet(),Map.Entry.comparingByValue()).getKey();note("Más registrado: "+top);}}card("K-pop","Rincón ILLIT · Wonhee ♡",accent("K-pop"));}

    private interface Work<T>{T run()throws Exception;}
    private interface Display<T>{void show(T result);}
    private <T> void load(String title,Work<T> task,Display<T> show){
        hideKeyboard();start(title);note("Consultando…");final int token=screenGeneration;
        workers.execute(()->{
            try{
                final T result=task.run();runOnUiThread(()->{
                    if(token!=screenGeneration||isFinishing())return;
                    start(title);
                    try{show.show(result);}catch(Exception e){card("No disponible",message(e),RED);}
                });
            }catch(Exception e){final String detail=message(e);runOnUiThread(()->{
                if(token==screenGeneration&&!isFinishing()){start(title);card("No disponible",detail,RED);}
            });}
        });
    }
    private String message(Exception e){
        String m=e.getMessage();if(m==null||m.isEmpty())m=e.getClass().getSimpleName();
        String key=prefs.getString("tdkey","");if(!key.isEmpty())m=m.replace(key,"[clave]");
        return m.length()>250?m.substring(0,250):m;
    }
    // GPS and permissions
    private boolean locationGranted(){
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED||
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;
    }
    private void withLocation(Runnable r){
        if(locationGranted())r.run();else{
            pendingLocation=r;
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},LOCATION_REQUEST);
        }
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==LOCATION_REQUEST){Runnable r=pendingLocation;pendingLocation=null;
            if(locationGranted()&&r!=null)r.run();else{start("Ubicación");card("Permiso necesario","Activa la ubicación de EvAPP en los ajustes del reloj.",RED);}}
    }
    private Location locate(boolean force)throws Exception{
        if(!locationGranted())throw new IOException("Permiso de ubicación no concedido");
        Location c=cachedLocation;
        if(!force&&c!=null&&System.currentTimeMillis()-c.getTime()<120000)return c;
        LocationManager m=(LocationManager)getSystemService(LOCATION_SERVICE);
        if(m==null)throw new IOException("Ubicación no disponible");
        List<String> providers=new ArrayList<>();
        for(String p:Arrays.asList(LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER)){
            try{if(m.isProviderEnabled(p))providers.add(p);}catch(Exception ignored){}
        }
        if(providers.isEmpty())throw new IOException("Activa la ubicación del reloj");
        if(!force)for(String p:providers){
            try{Location old=m.getLastKnownLocation(p);if(old!=null&&System.currentTimeMillis()-old.getTime()<120000){cachedLocation=old;return old;}}catch(Exception ignored){}
        }
        AtomicReference<Location> result=new AtomicReference<>();CountDownLatch latch=new CountDownLatch(1);
        LocationListener listener=new LocationListener(){
            @Override public void onLocationChanged(Location l){if(l!=null){result.compareAndSet(null,new Location(l));latch.countDown();}}
            @Override public void onStatusChanged(String provider,int status,Bundle extras){}
            @Override public void onProviderEnabled(String provider){}
            @Override public void onProviderDisabled(String provider){}
        };
        try{
            int started=0;
            for(String provider:providers)try{m.requestLocationUpdates(provider,0,0,listener,Looper.getMainLooper());started++;}catch(Exception ignored){}
            if(started==0)throw new IOException("No se pudo iniciar el GPS");
            latch.await(28,TimeUnit.SECONDS);
            Location l=result.get();if(l==null){
                // If the emulator or receiver already has a recent fix, use it after timeout.
                for(String provider:providers)try{Location old=m.getLastKnownLocation(provider);if(old!=null&&System.currentTimeMillis()-old.getTime()<120000){l=old;break;}}catch(Exception ignored){}
            }
            if(l==null)throw new IOException("No se ha obtenido ubicación. Prueba en el exterior.");
            cachedLocation=l;return l;
        }finally{try{m.removeUpdates(listener);}catch(Exception ignored){}}
    }
    private void explore(){withLocation(()->load("Explorar",()->locate(true),l->{
        card("Latitud",num(l.getLatitude(),6));card("Longitud",num(l.getLongitude(),6));
        card("Precisión GPS",l.hasAccuracy()?num(l.getAccuracy(),0)+" m":"Sin datos");card("Altitud",l.hasAltitude()?num(l.getAltitude(),1)+" m":"Sin datos");
        button("Actualizar GPS",this::explore);
    }));}
    private String coords(Location l){return "latitude="+l.getLatitude()+"&longitude="+l.getLongitude();}
    // HTTPS queries from native Android, not a WebView. No automatic financial polling.
    private Object json(String address)throws Exception{
        HttpURLConnection conn=(HttpURLConnection)new URL(address).openConnection();
        conn.setConnectTimeout(18000);conn.setReadTimeout(18000);conn.setRequestProperty("Accept","application/json");
        try{
            int status=conn.getResponseCode();
            InputStream raw=status>=200&&status<300?conn.getInputStream():conn.getErrorStream();
            if(raw==null)throw new IOException("HTTP "+status);
            String body;try(InputStream in=raw){body=new String(readAll(in),StandardCharsets.UTF_8);}
            Object obj=new JSONTokener(body).nextValue();
            if(status<200||status>=300){String msg=obj instanceof JSONObject?((JSONObject)obj).optString("message","HTTP "+status):"HTTP "+status;throw new IOException(msg);}
            if(obj instanceof JSONObject&&"error".equals(((JSONObject)obj).optString("status")))throw new IOException(((JSONObject)obj).optString("message","Error del proveedor"));
            return obj;
        }finally{conn.disconnect();}
    }
    private static byte[] readAll(InputStream in)throws IOException{
        ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] b=new byte[16384];int n;while((n=in.read(b))!=-1)o.write(b,0,n);return o.toByteArray();
    }
    private JSONObject get(String address)throws Exception{return (JSONObject)json(address);}
    private String val(JSONObject values,JSONObject units,String k){
        if(values.isNull(k)||!values.has(k))return "Sin datos";
        return textValue(values,k)+(units==null?"":" "+units.optString(k,""));
    }
    private void weather(){withLocation(()->load("Tiempo",()->get("https://api.open-meteo.com/v1/forecast?"+coords(locate(false))+"&current=temperature_2m,relative_humidity_2m,surface_pressure,wind_speed_10m,precipitation&daily=uv_index_max,sunrise,sunset&timezone=auto"),d->{
        JSONObject c=d.optJSONObject("current"),u=d.optJSONObject("current_units"),day=d.optJSONObject("daily");
        if(c==null){card("Tiempo","Sin datos",RED);return;}
        String[] keys={"temperature_2m","relative_humidity_2m","surface_pressure","wind_speed_10m","precipitation"};
        String[] labels={"Temperatura","Humedad","Presión","Viento","Precipitación"};
        for(int i=0;i<keys.length;i++)card(labels[i],val(c,u,keys[i]));
        if(day!=null){card("UV máximo",first(day,"uv_index_max"));card("Amanecer",first(day,"sunrise"));card("Atardecer",first(day,"sunset"));}
        note("Open-Meteo · estimaciones de modelo.");
    }));}
    private String first(JSONObject d,String k){JSONArray a=d.optJSONArray(k);return a==null||a.length()==0||a.isNull(0)?"Sin datos":a.optString(0);}
    private static final String[] POLLUTANTS={"pm2_5","pm10","nitrogen_dioxide","ozone","sulphur_dioxide","carbon_monoxide"};
    private static final String[] POLLUTANT_NAMES={"PM2,5","PM10","NO₂","O₃","SO₂","CO"};
    private String aqi(double x){return !Double.isFinite(x)?"Sin datos":x<=20?"Buena":x<=40?"Aceptable":x<=60?"Moderada":x<=80?"Mala":x<=100?"Muy mala":"Extremadamente mala";}
    private int aqiColor(double x){return !Double.isFinite(x)?MUTED:x<=20?GREEN:x<=40?0xffa3e635:x<=60?0xfffacc15:x<=80?0xfffb923c:RED;}
    private void air(){withLocation(()->load("Calidad ambiental",()->get("https://air-quality-api.open-meteo.com/v1/air-quality?"+coords(locate(false))+"&current=european_aqi,"+String.join(",",POLLUTANTS)+"&timezone=auto"),d->{
        JSONObject c=d.optJSONObject("current"),u=d.optJSONObject("current_units");if(c==null){card("Aire","Sin datos",RED);return;}
        double a=c.optDouble("european_aqi",Double.NaN);card("ICA europeo · estimado",num(a,0)+" · "+aqi(a),aqiColor(a));
        button("Mediciones cercanas",this::stations);button("Evolución 24 h",this::airHistory);
        for(int i=0;i<POLLUTANTS.length;i++)card(POLLUTANT_NAMES[i],val(c,u,POLLUTANTS[i]));
        card("Hora local del modelo",textValue(c,"time"));note("CAMS / Open-Meteo · estimación, no medición de estación.");
    }));}
    private void airHistory(){withLocation(()->load("Aire · últimas 24 h",()->get("https://air-quality-api.open-meteo.com/v1/air-quality?"+coords(locate(false))+"&hourly=european_aqi,pm2_5,pm10&past_days=1&forecast_days=1&timezone=auto"),d->{
        JSONObject h=d.optJSONObject("hourly");if(h==null){card("Histórico","Sin datos");return;}
        JSONArray times=h.optJSONArray("time");String now=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm",Locale.US).format(new java.util.Date());
        int end=0;if(times!=null)for(int i=0;i<times.length();i++)if(times.optString(i).compareTo(now)<=0)end=i+1;
        String[] keys={"european_aqi","pm2_5","pm10"},names={"ICA europeo","PM2,5","PM10"};
        for(int k=0;k<keys.length;k++){JSONArray values=h.optJSONArray(keys[k]);if(values==null)continue;ArrayList<Double> vs=new ArrayList<>();
            for(int i=Math.max(0,end-24);i<Math.min(end,values.length());i++){double v=values.optDouble(i,Double.NaN);if(Double.isFinite(v))vs.add(v);}
            if(vs.isEmpty()){card(names[k],"Sin datos");continue;}card(names[k],num(vs.get(vs.size()-1),1));chart(vs,GREEN);}
        note("Histórico de estimaciones CAMS; no observaciones.");
    }));}
    private void pollen(){withLocation(()->load("Polen",()->get("https://air-quality-api.open-meteo.com/v1/air-quality?"+coords(locate(false))+"&current=alder_pollen,birch_pollen,grass_pollen,mugwort_pollen,olive_pollen,ragweed_pollen&timezone=auto"),d->{
        JSONObject c=d.optJSONObject("current"),u=d.optJSONObject("current_units");if(c==null){card("Polen","Sin datos");return;}
        String[] keys={"alder_pollen","birch_pollen","grass_pollen","mugwort_pollen","olive_pollen","ragweed_pollen"},names={"Aliso","Abedul","Gramíneas","Artemisa","Olivo","Ambrosía"};
        for(int i=0;i<keys.length;i++)card(names[i],val(c,u,keys[i]));card("Hora del modelo",textValue(c,"time"));note("Open-Meteo / CAMS · cobertura estacional.");
    }));}
    private static class Reading{String name,value,detail;double km;Reading(String n,String v,String d,double k){name=n;value=v;detail=d;km=k;}}
    private void stations(){withLocation(()->load("Mediciones cercanas",()->{
        Location p=locate(false);JSONArray rows=(JSONArray)json("https://data.sensor.community/airrohr/v1/filter/area="+p.getLatitude()+","+p.getLongitude()+",20");
        Map<String,Reading> nearest=new LinkedHashMap<>();
        Map<String,String[]> names=new HashMap<>();
        names.put("P1",new String[]{"PM10","µg/m³"});names.put("P2",new String[]{"PM2,5","µg/m³"});
        names.put("temperature",new String[]{"Temperatura","°C"});names.put("humidity",new String[]{"Humedad","%"});names.put("pressure",new String[]{"Presión","Pa"});
        for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null)continue;
            JSONObject l=row.optJSONObject("location"),s=row.optJSONObject("sensor");JSONArray v=row.optJSONArray("sensordatavalues");
            if(l==null||s==null||v==null)continue;double lat=l.optDouble("latitude",Double.NaN),lon=l.optDouble("longitude",Double.NaN);
            if(!Double.isFinite(lat)||!Double.isFinite(lon))continue;double km=distance(p.getLatitude(),p.getLongitude(),lat,lon);if(km>20)continue;
            for(int j=0;j<v.length();j++){JSONObject q=v.optJSONObject(j);if(q==null)continue;String k=q.optString("value_type");String[] spec=names.get(k);
                if(spec==null||!Double.isFinite(q.optDouble("value",Double.NaN)))continue;Reading prev=nearest.get(k);
                if(prev==null||km<prev.km)nearest.put(k,new Reading(spec[0],textValue(q,"value")+" "+spec[1],"Sensor "+textValue(s,"id")+" · "+num(km,2)+" km · "+textValue(row,"timestamp")+" UTC",km));}
        }
        return nearest;
    },r->{
        note("Sensor.Community · red ciudadana, radio 20 km. Sensor más cercano por variable.");
        if(r.isEmpty())card("Sensores","No hay mediciones disponibles a 20 km");
        for(String k:Arrays.asList("P1","P2","temperature","humidity","pressure")){Reading x=r.get(k);if(x!=null){card(x.name,x.value);note(x.detail);}}
        note("NO₂, O₃, SO₂ y CO: sin fuente oficial de medición integrada.");button("Ver estimaciones",this::air);
    }));}
    private static double distance(double lat,double lon,double lat2,double lon2){
        double r=Math.PI/180, a=Math.pow(Math.sin((lat2-lat)*r/2),2)+Math.cos(lat*r)*Math.cos(lat2*r)*Math.pow(Math.sin((lon2-lon)*r/2),2);
        return 6371*2*Math.asin(Math.sqrt(Math.min(1,a)));
    }
    // Financial data and indicators; the same calculations as the former HTML module.
    private String favorites(){return prefs.getString("favorites","SPY,QQQ,BTC/USD");}
    private void settings(){
        start("Ajustes");note("Clave privada Twelve Data");
        EditText key=input("Clave Twelve Data",prefs.getString("tdkey",""),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        note("Favoritos separados por coma");
        EditText fav=input("SPY,QQQ,BTC/USD",favorites(),InputType.TYPE_CLASS_TEXT);
        button("Guardar",()->{hideKeyboard();prefs.edit().putString("tdkey",key.getText().toString().trim()).putString("favorites",fav.getText().toString().trim()).apply();markets();});
        button("Borrar clave",()->{prefs.edit().remove("tdkey").apply();settings();});
        note("La clave se guarda localmente. Las consultas se hacen al seleccionar un activo.");
    }
    private void markets(){
        start("Mercados");
        for(String s:favorites().split(",")){String symbol=s.trim();if(!symbol.isEmpty())button(symbol,()->quote(symbol));}
        button("Probar AAPL",()->quote("AAPL"));
        EditText symbol=input("Ticker", "", InputType.TYPE_CLASS_TEXT);button("Consultar activo",()->{hideKeyboard();String s=symbol.getText().toString().trim();if(!s.isEmpty())quote(s);});
        button("Configurar",this::settings);note("Cierres diarios · consultas manuales.");
    }
    private static class Series{String symbol,currency,date;ArrayList<Double> values=new ArrayList<>();}
    private void quote(String s){
        final String key=prefs.getString("tdkey","");
        load("Mercados",()->{
            if(key.isEmpty())throw new IOException("Configura tu clave Twelve Data");
            JSONObject d=get("https://api.twelvedata.com/time_series?symbol="+enc(s)+"&interval=1day&outputsize=60&apikey="+enc(key));
            JSONArray values=d.optJSONArray("values");if(values==null||values.length()<2)throw new IOException(d.optString("message","Historial insuficiente"));
            Series out=new Series();out.symbol=s;JSONObject meta=d.optJSONObject("meta");out.currency=meta==null?"":meta.optString("currency","");
            out.date=values.optJSONObject(0)==null?"":values.optJSONObject(0).optString("datetime","");
            for(int i=values.length()-1;i>=0;i--){JSONObject x=values.optJSONObject(i);if(x!=null){double v=x.optDouble("close",Double.NaN);if(Double.isFinite(v)&&v>0)out.values.add(v);}}
            if(out.values.size()<2)throw new IOException("Historial insuficiente");return out;
        },series->{
            ArrayList<Double> v=series.values;int n=v.size();double last=v.get(n-1),prev=v.get(n-2),change=(last/prev-1)*100;
            card(series.symbol,num(last,4)+" "+series.currency);card("Variación entre cierres",num(change,2)+" %",change>=0?GREEN:RED);heading(change>0?"STONKS ↗":change<0?"NOT STONKS ↘":"Sin variación");chart(v,change>=0?GREEN:RED);button("Últimos 7 registros",()->chart(v.subList(Math.max(0,n-7),n),change>=0?GREEN:RED));button("Últimos 30 registros",()->chart(v.subList(Math.max(0,n-30),n),change>=0?GREEN:RED));
            Map<String,String> a=analytics(v);for(Map.Entry<String,String> e:a.entrySet())card(e.getKey(),e.getValue());
            card("Última fecha",series.date);note("Twelve Data · "+n+" registros diarios. No cotización intradía.");button("Favoritos",this::markets);
        });
    }
    static Map<String,String> analytics(List<Double> v){
        int n=v.size(),from=Math.max(0,n-20);double mean=0,sd=0;
        for(int i=from;i<n;i++)mean+=v.get(i);mean/=n-from;for(int i=from;i<n;i++)sd+=Math.pow(v.get(i)-mean,2);sd=Math.sqrt(sd/(n-from));
        double gain=0,loss=0;for(int i=Math.max(1,n-14);i<n;i++){double d=v.get(i)-v.get(i-1);gain+=Math.max(0,d);loss+=Math.max(0,-d);}
        double rsi=loss>0?100-100/(1+gain/loss):gain>0?100:50;double peak=v.get(0),dd=0;
        for(double x:v){peak=Math.max(peak,x);dd=Math.min(dd,x/peak-1);}
        double e12=v.get(0),e26=e12;for(int i=1;i<n;i++){e12+=(v.get(i)-e12)*2/13;e26+=(v.get(i)-e26)*2/27;}
        Map<String,String> out=new LinkedHashMap<>();out.put("SMA 20",num(mean,2));out.put("RSI 14 (simple)",num(rsi,1));out.put("MACD 12/26",num(e12-e26,3));out.put("Bollinger 20",num(mean-2*sd,2)+" / "+num(mean+2*sd,2));out.put("Drawdown del periodo",num(dd*100,2)+" %");return out;
    }
    private void chart(List<Double> values,int color){
        View v=new View(this){
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c){super.onDraw(c);if(values.isEmpty())return;
                float w=getWidth(),h=getHeight(),pad=dp(7);double min=Collections.min(values),max=Collections.max(values),range=max-min;if(range==0)range=1;
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(STROKE);
                for(int i=1;i<=3;i++)c.drawLine(pad,h*i/4,w-pad,h*i/4,p);
                Path path=new Path();for(int i=0;i<values.size();i++){float x=pad+(w-2*pad)*i/Math.max(1,values.size()-1),y=(float)(h-pad-(h-2*pad)*(values.get(i)-min)/range);if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}
                p.setColor(color);p.setStrokeWidth(dp(2));c.drawPath(path,p);
            }
        };
        v.setContentDescription("Gráfico de evolución");v.setBackground(shape(CARD,0,12));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(96));lp.setMargins(0,dp(4),0,dp(4));content.addView(v,lp);
    }
    // RENPA: local original cartography and corrections preserved, no network required.
    private void nature(){
        start("RENPA");button("¿Estoy en RENPA?",()->withLocation(()->load("RENPA GPS",()->{Location l=locate(true);return result(l.getLatitude(),l.getLongitude(),l.hasAccuracy()?l.getAccuracy():null);},this::showResult)));
        button("Coordenadas",this::manualPoint);
        button("Buscar municipio",()->search("Municipio"));button("Buscar espacio",()->search("Espacio"));button("Buscar provincia",()->search("Provincia"));
        note("Cartografía local · edición 14/12/2026 · sin MPN.");
    }
    private void manualPoint(){
        start("Coordenadas");EditText lat=input("Latitud","",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED);
        EditText lon=input("Longitud","",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED);
        button("Consultar",()->{
            try{double y=Double.parseDouble(lat.getText().toString().replace(',','.')),x=Double.parseDouble(lon.getText().toString().replace(',','.'));
                load("RENPA punto",()->result(y,x,null),this::showResult);
            }catch(NumberFormatException e){card("Coordenadas","Introduce latitud y longitud válidas.",RED);}
        });
    }
    private static class PointResult{double lat,lon;Float acc;List<String> keys;Renpa model;}
    private PointResult result(double lat,double lon,Float acc)throws Exception{
        if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>90||Math.abs(lon)>180)throw new IOException("Coordenadas inválidas");
        PointResult r=new PointResult();r.lat=lat;r.lon=lon;r.acc=acc;r.model=model();r.keys=r.model.query(lon,lat);return r;
    }
    private void showResult(PointResult r){
        card(r.keys.isEmpty()?"Sin coincidencias":"En espacio protegido",r.keys.isEmpty()?"No se detecta protección en las capas andaluzas consultadas.":r.keys.size()+" designaciones en este punto",r.keys.isEmpty()?MUTED:GREEN);
        if(r.acc!=null)card("Precisión GPS",num(r.acc,0)+" m");
        for(String key:r.keys){JSONObject e=r.model.names.get(key);String[] parts=key.split("\\|\\|");
            card(e==null?(parts.length>1?parts[1]:key):e.optString("espacio"),e==null?(parts.length>2?parts[2]:"")+" · "+parts[0]:e.optString("tipo")+" · "+e.optString("figura"));}
        card("Coordenadas",num(r.lat,5)+", "+num(r.lon,5));
        note("Edición 14/12/2026. La incertidumbre del GPS puede afectar a puntos próximos al límite. No es certificación administrativa.");button("Más consultas",this::nature);
    }
    private Renpa model()throws Exception{
        if(renpa==null)synchronized(this){if(renpa==null)renpa=new Renpa(getAssets()::open);}
        return renpa;
    }
    private void search(String mode){load("Buscar "+mode,()->model(),m->{
        EditText field=input("Buscar…","",InputType.TYPE_CLASS_TEXT);LinearLayout results=new LinearLayout(this);results.setOrientation(LinearLayout.VERTICAL);add(results,2);
        field.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            public void onTextChanged(CharSequence s,int st,int before,int count){results.removeAllViews();String q=norm(s.toString());if(q.isEmpty())return;
                int shown=0;for(String id:m.options(mode)){String name=m.optionLabel(mode,id);if(!norm(name).contains(q))continue;
                    Button b=makeButton(name,()->detail(mode,id,m));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(3),0,dp(3));results.addView(b,lp);if(++shown==30)break;}
                if(shown==0)results.addView(label("Sin resultados",12,MUTED));}
            public void afterTextChanged(Editable e){}
        });
        note("Escribe parte del nombre.");
    });}
    private void detail(String mode,String id,Renpa m){
        hideKeyboard();start("RENPA");card("Consulta",m.optionLabel(mode,id));
        int count=0;
        if("Municipio".equals(mode)){
            JSONObject mun=m.municipalities.optJSONObject(id);JSONArray ar=mun==null?null:mun.optJSONArray("espacios");
            if(ar!=null)for(int i=0;i<ar.length();i++){JSONObject e=ar.optJSONObject(i);if(e==null||!m.allowed(id,e))continue;
                card(e.optString("espacio")+" · "+e.optString("tipo"),num(e.optDouble("solape_ha"),2)+" ha · "+num(e.optDouble("pct_municipio"),2)+" % municipio · "+num(e.optDouble("pct_espacio"),2)+" % espacio");count++;}
        } else {
            for(String code:m.municipalityIds){JSONObject mun=m.municipalities.optJSONObject(code);if(mun==null)continue;
                if("Provincia".equals(mode)&&!id.equals(mun.optString("provincia")))continue;
                JSONArray ar=mun.optJSONArray("espacios");if(ar==null)continue;
                for(int i=0;i<ar.length();i++){JSONObject e=ar.optJSONObject(i);if(e==null||!m.allowed(code,e)||("Espacio".equals(mode)&&!id.equals(Renpa.key(e))))continue;
                    card(mun.optString("nombre")+" · "+e.optString("espacio"),e.optString("tipo")+" · "+num(e.optDouble("solape_ha"),2)+" ha");count++;
                    if(count>=120)break;}
                if(count>=120)break;}
        }
        if(count==0)note("Sin relaciones admitidas.");if(count>=120)note("Primeras 120 relaciones. Acota con una consulta municipal.");
        note("No sumar superficies de figuras superpuestas.");button("Otra consulta",this::nature);
    }

    interface Assets{InputStream open(String name)throws IOException;}
    static final class Renpa {
        final JSONObject municipalities,index;
        final DoubleBuffer vertices;
        final JSONArray polygons,keys;
        final Map<String,JSONObject> names=new LinkedHashMap<>();
        final Set<String> excluded=new HashSet<>(),confirmed=new HashSet<>();
        final List<String> municipalityIds=new ArrayList<>(),spaceIds=new ArrayList<>(),provinces=new ArrayList<>();
        static final double A_AXIS=6378137.0,F=1/298.257222101,N=F/(2-F),E=Math.sqrt(F*(2-F)),K0=0.9996,
            N2=N*N,N3=N2*N,N4=N3*N,N5=N4*N,N6=N5*N,A=A_AXIS/(1+N)*(1+N2/4+N4/64+N6/256),EPS=0.000001;
        static final double[] ALPHA={N/2-2*N2/3+5*N3/16+41*N4/180-127*N5/288+7891*N6/37800,
            13*N2/48-3*N3/5+557*N4/1440+281*N5/630-1983433*N6/1935360,
            61*N3/240-103*N4/140+15061*N5/26880+167603*N6/181440,
            49561*N4/161280-179*N5/168+6601661*N6/7257600,34729*N5/80640-3418889*N6/1995840,212378941*N6/319334400};
        Renpa(Assets assets)throws Exception{
            municipalities=jsObject(assets,"data/RENPA_datos.js");JSONObject corrections=jsObject(assets,"correcciones-iniciales.js");
            addSet(excluded,corrections.getJSONArray("exclusiones"));addSet(confirmed,corrections.getJSONArray("confirmaciones"));
            index=jsObject(assets,"data/punto-indice.json");if(index.optInt("version")!=37||!"EPSG:25830".equals(index.optString("crs")))throw new IOException("Índice cartográfico incompatible");
            keys=index.getJSONArray("keys");polygons=index.getJSONArray("polygons");
            int bytes=index.getInt("bytes");if(bytes<=0||bytes%8!=0||bytes>100_000_000)throw new IOException("Tamaño cartográfico inválido");
            ByteBuffer b=ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN);
            JSONArray parts=index.optJSONArray("parts");if(parts==null){parts=new JSONArray();parts.put("punto-original.bin");}
            byte[] buf=new byte[65536];
            for(int i=0;i<parts.length();i++){String p=parts.getString(i);if(!p.matches("punto-original(?:-[0-9]{3})?\\.bin"))throw new IOException("Archivo cartográfico incompatible");
                try(InputStream in=assets.open("data/"+p)){int n;while((n=in.read(buf))!=-1){if(n>b.remaining())throw new IOException("Cartografía demasiado grande");b.put(buf,0,n);}}}
            if(b.position()!=bytes)throw new IOException("Cartografía incompleta");b.flip();vertices=b.asDoubleBuffer();
            TreeSet<String> prov=new TreeSet<>();
            Iterator<String> ids=municipalities.keys();while(ids.hasNext()){String id=ids.next();JSONObject m=municipalities.getJSONObject(id);municipalityIds.add(id);prov.add(m.optString("provincia"));
                JSONArray ar=m.optJSONArray("espacios");if(ar!=null)for(int j=0;j<ar.length();j++){JSONObject e=ar.optJSONObject(j);if(e!=null)names.put(key(e),e);}}
            provinces.addAll(prov);spaceIds.addAll(names.keySet());
            municipalityIds.sort(Comparator.comparing(id->norm(optionLabel("Municipio",id))));
            spaceIds.sort(Comparator.comparing(id->norm(optionLabel("Espacio",id))));
        }
        static JSONObject jsObject(Assets a,String name)throws Exception{
            String s;try(InputStream in=a.open(name)){s=new String(readAll(in),StandardCharsets.UTF_8);}
            int first=s.indexOf('{'),last=s.lastIndexOf('}');if(first<0||last<first)throw new IOException("Datos cartográficos inválidos: "+name);
            return new JSONObject(s.substring(first,last+1));
        }
        static void addSet(Set<String> out,JSONArray a)throws Exception{for(int i=0;i<a.length();i++)out.add(a.getString(i));}
        static String key(JSONObject e){return norm(e.optString("figura"))+"||"+norm(e.optString("espacio"))+"||"+norm(e.optString("tipo"));}
        boolean allowed(String id,JSONObject e){String k=id+"||"+key(e);return !excluded.contains(k)&&(confirmed.contains(k)||e.optDouble("pct_municipio")>0.1);}
        List<String> options(String mode){return "Municipio".equals(mode)?municipalityIds:"Espacio".equals(mode)?spaceIds:provinces;}
        String optionLabel(String mode,String id){
            if("Municipio".equals(mode)){JSONObject m=municipalities.optJSONObject(id);return m==null?id:m.optString("nombre")+" · "+m.optString("provincia");}
            if("Espacio".equals(mode)){JSONObject e=names.get(id);return e==null?id:e.optString("espacio")+" · "+e.optString("tipo");}return id;
        }
        static double asinh(double x){return Math.copySign(Math.log(Math.abs(x)+Math.hypot(x,1)),x);}
        static double atanh(double x){return .5*Math.log((1+x)/(1-x));}
        static double[] project(double lon,double lat){
            double t=Math.tan(Math.toRadians(lat)),l=Math.toRadians(lon+3),tp=Math.sinh(asinh(t)-E*atanh(E*t/Math.hypot(1,t)));
            double xi=Math.atan2(tp,Math.cos(l)),eta=asinh(Math.sin(l)/Math.hypot(tp,Math.cos(l))),x=eta,y=xi;
            for(int j=1;j<=ALPHA.length;j++){x+=ALPHA[j-1]*Math.cos(2*j*xi)*Math.sinh(2*j*eta);y+=ALPHA[j-1]*Math.sin(2*j*xi)*Math.cosh(2*j*eta);}
            return new double[]{500000+K0*A*x,K0*A*y};
        }
        int ring(int offset,int count,double x,double y){
            boolean inside=false;
            for(int i=0,j=count-1;i<count;j=i++){
                double ax=vertices.get(offset+2*j),ay=vertices.get(offset+2*j+1),bx=vertices.get(offset+2*i),by=vertices.get(offset+2*i+1);
                if(x>=Math.min(ax,bx)-EPS&&x<=Math.max(ax,bx)+EPS&&y>=Math.min(ay,by)-EPS&&y<=Math.max(ay,by)+EPS){
                    double dx=bx-ax,dy=by-ay,len=Math.hypot(dx,dy);if(len!=0?Math.abs((x-ax)*dy-(y-ay)*dx)<=EPS*len:Math.hypot(x-ax,y-ay)<=EPS)return 2;}
                if((ay>y)!=(by>y)&&x<ax+(bx-ax)*(y-ay)/(by-ay))inside=!inside;
            }return inside?1:0;
        }
        List<String> query(double lon,double lat)throws Exception{
            List<String> hits=new ArrayList<>();if(lon<-10||lon>1||lat<33||lat>41)return hits;
            double[] p=project(lon,lat);double x=p[0],y=p[1];TreeSet<Integer> ids=new TreeSet<>();
            for(int i=0;i<polygons.length();i++){JSONArray poly=polygons.getJSONArray(i);int id=poly.getInt(0);
                if(ids.contains(id)||x<poly.getDouble(1)-EPS||x>poly.getDouble(3)+EPS||y<poly.getDouble(2)-EPS||y>poly.getDouble(4)+EPS)continue;
                int start=poly.getInt(5);JSONArray lengths=poly.getJSONArray(6);int first=lengths.getInt(0),ext=ring(start,first,x,y);
                if(ext==0)continue;if(ext==2){ids.add(id);continue;}int offset=start+2*first;boolean excluded=false;
                for(int j=1;j<lengths.length();j++){int count=lengths.getInt(j),h=ring(offset,count,x,y);offset+=2*count;if(h==1){excluded=true;break;}}
                if(!excluded)ids.add(id);
            }for(int id:ids)hits.add(keys.getString(id));return hits;
        }
    }
}