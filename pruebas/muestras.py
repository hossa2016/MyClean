import datetime, os, random, shutil, subprocess, urllib.request
from PIL import Image, ImageFilter, ImageEnhance, ImageDraw
os.makedirs('m/DCIM/Camera', exist_ok=True); os.makedirs('m/DCIM/Screenshots', exist_ok=True)
W='m/Android/media/com.whatsapp/WhatsApp/Media/'
for d in ['WhatsApp Images/Sent','WhatsApp Video','WhatsApp Voice Notes/202612','WhatsApp Stickers','WhatsApp Documents']: os.makedirs(W+d, exist_ok=True)
os.makedirs('m/Download', exist_ok=True)
C='m/DCIM/Camera/'
for i in range(1, 25):
    p = f'{C}foto{i:02}.jpg'
    urllib.request.urlretrieve(f'https://picsum.photos/seed/limpia{i}/1600/1200', p)
    im = Image.open(p).convert('RGB')
    if i in (2, 5, 9, 14): im.filter(ImageFilter.GaussianBlur(9)).save(f'{C}borrosa{i:02}.jpg', quality=90)
    if i in (3, 7, 11):
        for k in (1, 2): ImageEnhance.Brightness(im.crop((8*k, 6*k, 1600-4*k, 1200-3*k))).enhance(1+.04*k).save(f'{C}foto{i:02}_rafaga{k}.jpg', quality=88)
    if i in (4, 8): open(f'{C}foto{i:02}_copia.jpg', 'wb').write(open(p, 'rb').read())
    if i < 6: im.resize((800, 600)).save(f'{W}WhatsApp Images/IMG-{i}-WA.jpg')
    if i < 3: im.resize((512, 512)).save(f'{W}WhatsApp Stickers/STK-{i}.webp')
for i in range(5):
    s = Image.new('RGB', (1080, 2400), (240, 242, 245)); d = ImageDraw.Draw(s)
    for y in range(12): d.rounded_rectangle((60+300*(y%2), 200+y*170, 760+280*(y%2), 330+y*170), 30, fill=(random.randint(80,220),)*3)
    s.save(f'm/DCIM/Screenshots/Screenshot_2026010{i+1}.png')
ff = lambda *a: subprocess.run(['ffmpeg','-loglevel','error','-y',*a], check=True)
ff('-f','lavfi','-i','testsrc2=s=1920x1080:r=30:d=8','-f','lavfi','-i','sine=440:d=8','-c:v','libx264','-b:v','24M','-minrate','24M','-maxrate','24M','-bufsize','24M','-pix_fmt','yuv420p','-c:a','aac', C+'viaje.mp4')
ff('-f','lavfi','-i','testsrc2=s=1080x1920:r=30:d=6','-c:v','libx264','-b:v','20M','-minrate','20M','-maxrate','20M','-bufsize','20M','-pix_fmt','yuv420p', C+'vertical.mp4')
ff('-i', C+'viaje.mp4','-t','4','-s','640x360','-b:v','1M', W+'WhatsApp Video/VID-1-WA.mp4')
open(W+'WhatsApp Voice Notes/202612/PTT-1.opus','wb').write(os.urandom(400000))
open(W+'WhatsApp Documents/contrato.pdf','wb').write(os.urandom(900000))
open('m/Download/instalador.apk','wb').write(os.urandom(30_000_000))
factura=os.urandom(400_000)
for n in ('factura.pdf','factura (1).pdf','factura (2).pdf'): open('m/Download/'+n,'wb').write(factura)
os.makedirs(W+'WhatsApp Documents/Sent',exist_ok=True); open(W+'WhatsApp Documents/Sent/enviado.pdf','wb').write(os.urandom(300_000))
ff('-f','lavfi','-i','sine=330:d=9','-af','volume=8','-c:a','libmp3lame','-b:a','128k','-metadata','title=Cancion','m/Download/cancion.mp3')
open('m/Download/viejo.zip','wb').write(os.urandom(12_000_000))

# ubicación y fechas de otros años
def con_exif(origen, destino, fecha, lugar=False):
    im = Image.open(origen); ex = Image.Exif()
    ex[0x8769] = {0x9003: fecha}
    ex[0x0132] = fecha
    if lugar: ex[0x8825] = {1: 'N', 2: (4.0, 36.0, 35.0), 3: 'W', 4: (74.0, 4.0, 54.0)}
    im.save(destino, exif=ex, quality=90)
    t = datetime.datetime.strptime(fecha, '%Y:%m:%d %H:%M:%S').replace(tzinfo=datetime.timezone.utc).timestamp()
    os.utime(destino, (t, t))
hoy = datetime.datetime.now(datetime.timezone.utc)
con_exif(C+'foto15.jpg', C+'gps.jpg', '2026:03:04 10:00:00', True)
for a, f in ((2025, 'foto16'), (2023, 'foto17'), (2023, 'foto18')):
    con_exif(f'{C}{f}.jpg', f'{C}recuerdo{a}_{f}.jpg', f'{a}:{hoy.month:02}:{hoy.day:02} 12:00:00')
ff('-i', C+'viaje.mp4', '-c', 'copy', '-metadata', 'location=+04.6097-074.0817/', '-metadata', 'location-eng=+04.6097-074.0817/', '-f', 'mov', 'm/v.mp4'); os.replace('m/v.mp4', C+'viaje.mp4')
shutil.copy(C+'foto19.jpg', f'{W}WhatsApp Images/IMG-2022{hoy.month:02}{hoy.day:02}-WA0001.jpg')
for i in range(1, 6): os.utime(f'm/DCIM/Screenshots/Screenshot_2026010{i}.png', (1767600000, 1767600000))
