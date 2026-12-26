import re, subprocess, time
PK = 'com.hossa.limpiafotos'
def sh(*a, **k): return subprocess.run(['adb', *a], capture_output=True, **k).stdout
def arbol():
    for _ in range(4):
        sh('shell', 'uiautomator', 'dump', '/sdcard/ui.xml')
        x = sh('shell', 'cat', '/sdcard/ui.xml').decode('utf8', 'ignore')
        if '<node' in x: return x
        time.sleep(1)
    return ''
def nodos():
    r = []
    for n in re.findall(r'<node[^>]*>', arbol()):
        g = lambda k: (re.search(rf' {k}="([^"]*)"', n) or [0, ''])[1]
        b = list(map(int, re.findall(r'\d+', g('bounds'))))
        r.append((g('text') or g('content-desc'), ((b[0]+b[2])//2, (b[1]+b[3])//2)))
    return r
def hay(t, seg=15):
    fin = time.time() + seg
    while time.time() < fin:
        for x, p in nodos():
            if t in x: return p
        time.sleep(1)
def tocar(t, seg=15):
    p = hay(t, seg)
    print('tocar', t, 'ok' if p else 'NO ESTÁ')
    if p: sh('shell', 'input', 'tap', str(p[0]), str(p[1]))
    time.sleep(1.5); return p
def ir(p):
    sh('shell', 'am', 'start', '-n', f'{PK}/.MainActivity', '--activity-single-top', '--es', 'pantalla', p); time.sleep(3)
def foto(n): open(f'salida/{n}.png', 'wb').write(sh('exec-out', 'screencap', '-p'))
ir('Inicio'); time.sleep(12); foto('F1_inicio')
for p in ['Guiada', 'Bateria', 'SinUsar', 'WhatsApp', 'Mapa', 'Historial', 'Recuerdos', 'Collage', 'Editar', 'Escaner']:
    ir(p); time.sleep(2); vivo = sh('shell', 'pidof', PK).strip(); print(p, 'vivo' if vivo else 'SE CERRÓ'); foto('F2_' + p)
from PIL import Image
import io
ir('Escaner')
for i in range(12):
    time.sleep(3)
    m = Image.open(io.BytesIO(sh('exec-out', 'screencap', '-p'))).convert('L').resize((40, 88)).crop((4, 30, 36, 55))
    v = sum(m.getdata()) / (32 * 25)
    print('cámara', i, round(v)); 
    if v > 25: break
foto('F4_escaner'); print(sh('shell', 'logcat -d | grep -E "CameraX|Camera2|CameraStateMachine|CameraController" | grep -E " [WE] " | tail -25').decode())
ir('Privada'); sh('shell', 'locksettings', 'set-pin', '1234')
tocar('Abrir'); time.sleep(2); sh('shell', 'input', 'text', '1234'); sh('shell', 'input', 'keyevent', '66'); time.sleep(4)
print('carpeta privada tras actualizar:', [x for x, _ in nodos() if 'guardada' in x or 'leer' in x])
sh('shell', 'locksettings', 'clear', '--old', '1234')
ir('Comprimir'); tocar('Ahorra más')
n = [(x, p) for x, p in nodos() if x.endswith('.mp4') or '\u2192' in x]
print('videos', [x for x, _ in n])
if n:
    sh('shell', 'input', 'tap', *map(str, n[0][1])); time.sleep(1.5)
    tocar('Comprimir 1'); time.sleep(1)
    sh('shell', 'input', 'keyevent', '3'); time.sleep(2)
    print('servicio fuera de la app:', 'ServicioVideo' in sh('shell', 'dumpsys', 'activity', 'services', PK).decode())
    time.sleep(45); ir('Comprimir'); print('terminó:', bool(hay('1 de 1 comprimidos', 60))); foto('F3_comprimido')
ir('Pdf')
for x, p in nodos()[:]:
    if x.endswith('.jpg'): sh('shell', 'input', 'tap', *map(str, p)); break
time.sleep(1); tocar('Seguir'); tocar('Crear PDF'); print('pdf:', bool(hay('PDF creado', 30)))

sh('shell', 'input', 'keyevent', '3'); time.sleep(2)
sh('shell', 'input', 'swipe', '540', '1900', '540', '500', '250'); time.sleep(3); foto('F5_cajon')
print('en el cajón:', [x for x, _ in nodos() if x in ('Iris', 'Limpia Fotos')])
