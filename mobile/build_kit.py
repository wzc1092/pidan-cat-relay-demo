"""Refresh the offline web kit from the same print inputs the Android app exports."""
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED
import shutil

mobile=Path(__file__).resolve().parent
assets=mobile/'android/assets'
web=mobile.parent/'h5/public'
files={
    'make/warm.3mf':'01-H3C-黄门或黑白门-四盘.3mf',
    'make/tag.3mf':'02-H3C-补件-猫牌和六钉.3mf',
    'make/classic.3mf':'03-X2D-黑白门-双盘.3mf',
    'make/assembly.pdf':'安装附册.pdf',
    'make/outline.pdf':'42毫米箱壁纸样.pdf',
    'make/clearance.pdf':'6英寸通行圆卡.pdf',
    'guide/cat-note-a4.pdf':'猫窝纸条-A4.pdf',
}
with ZipFile(web/'kit.zip','w') as z:
    for src,name in files.items():
        z.writestr(ZipInfo(name),(assets/src).read_bytes(),compress_type=ZIP_DEFLATED)
    z.writestr(ZipInfo('先读我.txt'),(mobile.parent/'docs/PRINT.md').read_bytes(),compress_type=ZIP_DEFLATED)
shutil.copyfile(assets/'make/assembly.pdf',web/'guide.pdf')
shutil.copyfile(assets/'make/box.jpg',web/'box.jpg')
print('Updated kit.zip, guide.pdf and box.jpg')
