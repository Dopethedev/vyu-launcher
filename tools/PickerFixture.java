import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.HexFormat;
import javax.imageio.ImageIO;

// Generates a deterministic test chart, no image inputs or external dependencies.
// The file is stored sideways, with EXIF orientation 6 (rotate clockwise 90 degrees).
class PickerFixture {
    public static void main(String[] args) throws Exception {
        var fixture = new BufferedImage(4000,1800, BufferedImage.TYPE_INT_RGB);
        var g = fixture.createGraphics();
        g.translate(0,1800);
        g.rotate(-Math.PI/2);
        for (int y=0;y<4000;y+=8) for(int x=0;x<1800;x+=8) {
            int b=((x^y)&8)==0 ? 80 : 200;
            g.setColor(new Color(x*255/1800,y*255/4000,b));
            g.fillRect(x,y,8,8);
        }
        g.setFont(new Font("SansSerif",Font.BOLD,140));
        g.setColor(Color.WHITE);
        g.drawString("TOP",730,380);
        g.drawString("ORIENTATION 6",268,2000);
        g.drawString("BOTTOM",545,3770);
        g.dispose();
        var stream=new ByteArrayOutputStream();
        ImageIO.write(fixture,"jpg",stream);
        try (var out=new FileOutputStream(args[0])) {
            out.write(HexFormat.of().parseHex("ffd8ffe100224578696600004d4d002a00000008000101120003000000010006000000000000"));
            out.write(stream.toByteArray(),2,stream.size()-2);
        }
    }
}
