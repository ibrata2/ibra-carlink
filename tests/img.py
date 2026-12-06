# img.py <png> -> prints how "busy" the centre of the image is (0 = flat colour)
import sys
from PIL import Image, ImageStat
im = Image.open(sys.argv[1]).convert("L")
w, h = im.size
c = im.crop((w // 4, h // 4, 3 * w // 4, 3 * h // 4))
print(int(ImageStat.Stat(c).stddev[0]))
