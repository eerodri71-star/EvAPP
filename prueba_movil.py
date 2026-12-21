import subprocess,time,re,xml.etree.ElementTree as ET
from pathlib import Path
out=Path('pruebas');out.mkdir(exist_ok=True)
def adb(*args):return subprocess.check_output(['adb',*args],timeout=45)
def screen():
    adb('shell','uiautomator','dump','/sdcard/ev.xml');return ET.fromstring(adb('shell','cat','/sdcard/ev.xml'))
def find(text):
    for _ in range(8):
        for n in screen().iter('node'):
            if n.get('text')==text:return n
        time.sleep(1)
    raise AssertionError(text)
def tap(text):
    n=find(text); x,y,X,Y=map(int,re.findall(r'\d+',n.get('bounds')));adb('shell','input','tap',str((x+X)//2),str((y+Y)//2))
try:
    adb('install','-g','app/build/outputs/apk/debug/app-debug.apk');adb('shell','input','keyevent','224');adb('shell','wm','dismiss-keyguard');adb('shell','am','start','-W','-n','es.evapp.mobile/es.evapp.watch.MainActivity');find('EvAPP')
    for name,expected in [('Gimnasio','Registrar ejercicio'),('Recetario','Nueva receta'),('Eva comiendo','Añadir recuerdo'),('Flora','Nueva observación'),('Senderismo','Registrar ruta'),('Wrapped','EvAPP Wrapped')]:
        tap(name);find(expected);(out/(name.replace(' ','_')+'.png')).write_bytes(adb('exec-out','screencap','-p'));tap('‹ Inicio');print('OK navegación',name)
finally:
    (out/'logcat.txt').write_bytes(adb('logcat','-d'));(out/'final.png').write_bytes(adb('exec-out','screencap','-p'))
