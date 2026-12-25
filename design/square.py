# Original outlines for Qingke Square. Run with Python and fonttools to regenerate the bundled TTF.
from pathlib import Path
from math import hypot
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen

# Tabular digits. Use clockwise outer paths, counterclockwise counters.
digits = [
    [[(0,0),(0,700),(590,700),(590,0)],[(174,151),(416,151),(416,549),(174,549)]],
    [[(48,0),(48,141),(232,141),(232,509),(58,435),(58,600),(277,700),(409,700),(409,141),(560,141),(560,0)]],
    [[(0,0),(0,430),(416,430),(416,550),(10,550),(10,700),(590,700),(590,283),(174,283),(174,150),(590,150),(590,0)]],
    [[(0,0),(0,150),(416,150),(416,280),(121,280),(121,425),(416,425),(416,550),(0,550),(0,700),(590,700),(590,376),(537,353),(590,322),(590,0)]],
    [[(0,130),(0,700),(168,700),(168,284),(359,284),(359,700),(527,700),(527,284),(592,284),(592,130),(527,130),(527,0),(359,0),(359,130)]],
    [[(0,0),(0,150),(416,150),(416,270),(0,270),(0,700),(580,700),(580,550),(174,550),(174,417),(590,417),(590,0)]],
    [[(0,0),(0,700),(572,700),(572,550),(174,550),(174,438),(590,438),(590,0)],[(174,146),(416,146),(416,295),(174,295)]],
    [[(114,0),(389,545),(0,545),(0,700),(590,700),(590,566),(314,0)]],
    [[(0,0),(0,316),(53,350),(9,387),(9,700),(581,700),(581,387),(537,350),(590,316),(590,0)],[(170,140),(420,140),(420,283),(170,283)],[(178,417),(412,417),(412,560),(178,560)]],
    [[(18,0),(18,150),(416,150),(416,262),(0,262),(0,700),(590,700),(590,0)],[(174,405),(416,405),(416,554),(174,554)]],
]
glyphs, metrics = {}, {}
def add(name, paths, width=660, inset=35):
    pen = TTGlyphPen(None)
    for i, path in enumerate(paths):
        for j, (x,y) in enumerate(path):
            prev, nxt = path[j-1], path[(j+1)%len(path)]
            # Larger radii on bowl corners, small fillets at terminals.
            radius = 31 if i or name == 'colon' else 98 if min(hypot(a-x,b-y) for a,b in [prev,nxt])>200 else 18
            def tangent(a,b):
                t = min(.45,radius/hypot(a-x,b-y))
                return (round(x+inset+t*(a-x)),round(y+t*(b-y)))
            (pen.lineTo if j else pen.moveTo)(tangent(*prev))
            pen.qCurveTo((x+inset,y),tangent(*nxt))
        pen.closePath()
    glyphs[name] = pen.glyph()
    metrics[name] = (width,min((x+inset for p in paths for x,y in p),default=0))

add('.notdef',digits[0])
add('space',[],285)
add('colon',[[(0,y),(0,y+156),(156,y+156),(156,y)] for y in (83,461)],280,62)
for i, paths in enumerate(digits):
    add('digit'+str(i),paths)
font = FontBuilder(1000,isTTF=True)
font.setupGlyphOrder(list(glyphs))
font.setupCharacterMap({32:'space',58:'colon',**{48+i:'digit'+str(i) for i in range(10)}})
font.setupGlyf(glyphs)
font.setupHorizontalMetrics(metrics)
font.setupHorizontalHeader(ascent=850,descent=-150)
font.setupNameTable(dict(familyName='Qingke Square',styleName='Bold',uniqueFontIdentifier='QingkeSquare-Bold-1.0',
                         fullName='Qingke Square Bold',psName='QingkeSquare-Bold',version='Version 1.0'))
font.setupOS2(sTypoAscender=850,sTypoDescender=-150,usWinAscent=850,usWinDescent=150,usWeightClass=700,fsSelection=32)
font.setupPost()
font.font['head'].macStyle=1
font.font['head'].created=font.font['head'].modified=3881000000
font.font.recalcTimestamp=False
font.save(Path(__file__).resolve().parents[1]/'app/src/main/res/font/qingke_square.ttf')
