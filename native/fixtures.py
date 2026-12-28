"""Host-only checks. Requires numpy, tifffile, Pillow, ffmpeg and ffprobe."""
import sys, subprocess as sub, tempfile, pathlib, numpy as np, tifffile, wave, time, json
from PIL import Image
from pathlib import Path
with tempfile.TemporaryDirectory() as tmp:
    path=Path(tmp)
    def run(*args):
        return sub.check_output(args,cwd=path).decode().strip()
    def ff(*args):
        run('ffmpeg','-nostdin','-v','error','-xerror','-y','-threads','2','-filter_threads','2',*args)
    def inspect(f):
        return json.loads(run('ffprobe','-v','error','-show_streams','-of','json',f))['streams'][0]
    print(run('ffmpeg','-version').splitlines()[0])
    x=(np.arange(96000,dtype=np.int32)%4096-2048).astype('<i2')
    with wave.open(str(path/'source.wav'),'wb') as f:
        f.setparams((2,2,48000,0,'NONE',''))
        f.writeframes(x.tobytes())
    for codec in ('pcm_u8','pcm_s16le','pcm_s24le','pcm_s32le','pcm_f32le','pcm_f64le','libvorbis','flac','aac'):
        ext={'aac':'m4a','libvorbis':'ogg','flac':'flac'}.get(codec,'wav')
        out='audio.'+ext
        t=time.monotonic()
        ff('-i','source.wav','-map','0:a:0','-c:a',codec,'-ar','48000',*(['-rf64','auto'] if ext=='wav' else []),out)
        a=inspect(out)
        assert a['channels']==2 and int(a['sample_rate'])==48000 and abs(float(a['duration'])-1)<0.05
        ff('-i',out,'-f','s16le','decoded.pcm')
        if codec not in ['pcm_u8','libvorbis','aac']:
            assert x.tobytes()==(path/'decoded.pcm').read_bytes()
        print(codec,'OK',round(1000*(time.monotonic()-t)),'ms incl probe and decode')
    ff('-i','source.wav','-c:a','pcm_s24le','-ar','96000','out.w64')
    assert int(inspect('out.w64')['sample_rate'])==96000
    print('Wave64 resampling OK')
    pixels=np.random.default_rng(42).integers(0,256,(256,384,3),dtype=np.uint8)
    Image.fromarray(pixels).save(path/'a.png')
    ff('-i','a.png','-frames:v','1','-update','1','-f','image2','-c:v','jpeg2000','-pred','1','-format','jp2','-pix_fmt','rgb24','a.jp2')
    assert np.array_equal(pixels,np.array(Image.open(path/'a.jp2')))
    print('Reversible JP2 RGB pixel comparison OK')
    import shutil
    if shutil.which("cjxl") and shutil.which("djxl"):
        Image.fromarray(pixels).save(path/'orig.jpg',quality=87)
        run("cjxl","orig.jpg","test.jxl","--lossless_jpeg=1","--num_threads=2")
        run("djxl","test.jxl","restore.jpg","--num_threads=2")
        assert (path/"orig.jpg").read_bytes()==(path/"restore.jpg").read_bytes()
        print("JPEG reconstruction byte comparison OK")
        run("cjxl","a.png","pixels.jxl","-d","0","--num_threads=2")
        run("djxl","pixels.jxl","pixels.png","--num_threads=2")
        assert np.array_equal(pixels,np.array(Image.open(path/"pixels.png")))
        print("JPEG XL lossless RGB comparison OK")
    if len(sys.argv)>1:
        raw=str(Path(sys.argv[1]).resolve())
        tags=[(50706,'B',4,(1,4,0,0),False),(50707,'B',4,(1,1,0,0),False),(50708,'s',0,'Toolkit Camera',False),(271,'s',0,'Toolkit',False),(272,'s',0,'Fixture',False),(33421,'H',2,(2,2),False),(33422,'B',4,(0,1,1,2),False),(50717,'I',1,4095,False),(50721,'2i',9,tuple([n for i in range(9) for n in (1 if i%4==0 else 0,1)]),False),(50778,'H',1,21,False)]
        tifffile.imwrite(path/'sensor.dng',np.arange(256*384,dtype=np.uint16).reshape(256,384)%4096,photometric=32803,extratags=tags,metadata=None)
        print(run(raw,'sensor.dng','info'))
        t=time.monotonic()
        run(raw,'sensor.dng','out.tiff','0','1','0','3','0')
        print('Synthetic Bayer development',round(1000*(time.monotonic()-t)),'ms')
        assert inspect('out.tiff')['pix_fmt'].startswith('rgb48')
        ff('-i','out.tiff','-pix_fmt','rgb48be','-frames:v','1','-update','1','out.png')
        assert inspect('out.png')['pix_fmt']=='rgb48be'
        print('16-bit RAW → TIFF → PNG OK')
