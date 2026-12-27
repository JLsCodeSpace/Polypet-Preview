package cn.edu.buaa.soft.polypet.plugin.neon;

import javafx.scene.image.Image;
import org.junit.jupiter.api.Test;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import static org.junit.jupiter.api.Assertions.*;

class NeonTest {
    @Test void compare() throws Exception {
        var pack=NeonPack.load();
        assertEquals(12,pack.actions().size());
        assertEquals(203,pack.baseline());
        assertTrue(pack.animation("idle").orElseThrow().hasBlinkFrames());
        var idle=pack.animation("idle").orElseThrow();
        assertEquals(1000,idle.frames().getFirst().duration().toMillis());
        assertSame(idle.frames().get(1).sheet(),idle.frames().getLast().sheet());
        var pixels=idle.frames().getFirst().sheet().getPixelReader();
        assertEquals(0,pixels.getArgb(33,135)>>>24);
        assertTrue((pixels.getArgb(35,135)>>>24)>210);
        assertTrue((pixels.getArgb(96,140)>>>24)>245);
        assertEquals(150,pack.animation("tap-left").orElseThrow().frames().getFirst().duration().toMillis());
        var original=new Image(getClass().getResourceAsStream("/neon/spritesheet.png"));
        var panel=new BufferedImage(768,416,BufferedImage.TYPE_INT_RGB);
        var g=panel.createGraphics();
        for(int row=0;row<2;row++) {
            g.setColor(new java.awt.Color(row==0?0x222633:0xf4e7d2));
            g.fillRect(0,row*208,768,208);
            for(int k=0;k<2;k++) {
                var clean=pack.animation(k==0?"idle":"tap-left").orElseThrow().frames().get(0).sheet();
                for(int y=0;y<208;y++) for(int x=0;x<192;x++) {
                    int c=original.getPixelReader().getArgb(x+192*k,y+11*208*k);
                    int v=clean.getPixelReader().getArgb(x,y);
                    g.setColor(new java.awt.Color(c,true));
                    g.fillRect(x+384*k,y+208*row,1,1);
                    g.setColor(new java.awt.Color(v,true));
                    g.fillRect(x+384*k+192,y+208*row,1,1);
                    if(k==0 && x==96 && y==140) assertEquals(c,v);
                }
            }
        }
        g.dispose();
        var poses=new BufferedImage(192*5,208*2,BufferedImage.TYPE_INT_RGB);
        var paint=poses.createGraphics();
        paint.setColor(new java.awt.Color(0x424965));
        paint.fillRect(0,0,960,416);
        int slot=0;
        for(String action:java.util.List.of("idle","waving","jumping","failed","waiting","arms-crossed","review","mouth-open","swallow","tap-right")) {
            var clip=pack.animation(action).orElseThrow();
            var frames=clip.hasBlinkFrames()?clip.blinkFrames():clip.frames();
            var frame=frames.get(frames.size()/2).sheet().getPixelReader();
            for(int y=0;y<208;y++) for(int x=0;x<192;x++){
                paint.setColor(new java.awt.Color(frame.getArgb(x,y),true));
                paint.fillRect(slot%5*192+x,slot/5*208+y,1,1);
            }
            slot++;
        }
        paint.dispose();
        ImageIO.write(poses,"png",new File("target/poses.png"));
        ImageIO.write(panel,"png",new File("target/compare.png"));
    }
}
