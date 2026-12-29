"""Makes turned.heic, the synthetic HEIC of the tests: four colours, stored lying (640 x 480) with a note of the container (irot) that it is shown upright, so
blue, red / white, green in 480 x 640. The file is kept in the repository because only this needs the encoder:

    python3 -m venv /tmp/heif && /tmp/heif/bin/pip install pillow-heif==1.9.0 pillow==13.0.0
    /tmp/heif/bin/python tests/fixtures/heic/make.py
"""
import pathlib

from PIL import Image
from pillow_heif.constants import HeifCompressionFormat
from pillow_heif.misc import CtxEncode

picture = Image.new('RGB', (640, 480), (240, 240, 240))
for at, colour in (((0, 0), (220, 30, 30)), ((320, 0), (30, 160, 60)), ((0, 240), (30, 60, 200))):
    picture.paste(colour, (*at, at[0] + 320, at[1] + 240))
heic = CtxEncode(HeifCompressionFormat.HEVC, quality=60)
heic.add_image(picture.size, picture.mode, picture.tobytes(), image_orientation=6, primary=True)
with open(pathlib.Path(__file__).parent / 'turned.heic', 'wb') as file:
    heic.save(file)
