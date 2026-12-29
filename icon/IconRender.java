import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Draw the Yinli launcher motif without fonts or external assets. */
public final class IconRender {
    static final float S=108f;
    static Shape scale(Graphics2D g,float x,float y,float w,float h,double factor){
        g.scale(factor/factor, 1); return null;
    }
    static void draw(Graphics2D g,float factor,int size,boolean bleed) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_RENDERING,RenderingHints.VALUE_RENDER_QUALITY);
        float s=size/S;
        g.scale(s,s);
        // A very quiet depth gradient stays inside the original Yinli palette.
        Color top=new Color(0x123438), bottom=new Color(0x0D282D);
        if (bleed) {
            g.setPaint(new GradientPaint(0,0,top,0,S,bottom));
            g.fill(new Rectangle2D.Float(0,0,S,S));
        } else {
            g.setPaint(new GradientPaint(0,3,top,0,105,bottom));
            g.fill(new RoundRectangle2D.Float(3,3,102,102,56,56));
        }
        // Soft halo and original orb; preserve the mint-on-deep-teal silhouette.
        g.setPaint(new RadialGradientPaint(new Point2D.Float(49,49),37,new float[]{0f,1f},
                new Color[]{new Color(39,99,94,96),new Color(39,99,94,0)}));
        g.fill(new Ellipse2D.Float(15,19,78,78));
        g.setColor(new Color(0x27635E));
        g.fill(new Ellipse2D.Float(15,19,78,78));
        g.setPaint(new RadialGradientPaint(new Point2D.Float(44,41),44,new float[]{0f,0.55f,1f},
                new Color[]{new Color(49,124,113,138),new Color(39,99,94,42),new Color(16,44,49,0)}));
        g.fill(new Ellipse2D.Float(15,19,78,78));
        // Rounded waveform from the existing Yinli launcher vector.
        g.setColor(new Color(0x89F1C8));
        g.setStroke(new BasicStroke(7,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        Path2D wave=new Path2D.Float();
        wave.moveTo(33,46); wave.lineTo(33,61);
        wave.moveTo(45,32); wave.lineTo(45,76);
        wave.moveTo(57,41); wave.lineTo(57,66);
        wave.moveTo(69,30); wave.lineTo(69,64); wave.quadTo(69,78,56,79);
        g.draw(wave);
        // Four-point spark, same contour and tint as Yinli's launcher icon.
        Path2D star=new Path2D.Float();
        star.moveTo(80,14); star.quadTo(81,25,91,26); star.quadTo(81,27,80,38);
        star.quadTo(78,27,68,26); star.quadTo(78,25,80,14); star.closePath();
        g.setColor(new Color(0xF2FFF8)); g.fill(star);
    }
    static BufferedImage image(int size, boolean bleed) {
        // Supersample for clean curves at the store's small avatar sizes.
        int render=size*3;
        BufferedImage big=new BufferedImage(render,render,BufferedImage.TYPE_INT_ARGB);
        Graphics2D bg=big.createGraphics();draw(bg,1,render,bleed);bg.dispose();
        BufferedImage out=new BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING,RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(big,0,0,size,size,null);g.dispose();return out;
    }
    public static void main(String[] args)throws Exception {
        File dir=new File(args[0]);dir.mkdirs();
        ImageIO.write(image(512,true),"PNG",new File(dir,"icon.png"));
        ImageIO.write(image(512,false),"PNG",new File(dir,"yinli-plugin-icon-rounded.png"));
        // Preview in a restrained store/row mockup. No text in the icon itself.
        int W=960,H=540;BufferedImage board=new BufferedImage(W,H,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=board.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0,0,new Color(0xEDF4F2),W,H,new Color(0xD7E8E3)));g.fillRect(0,0,W,H);
        g.setColor(new Color(255,255,255,235));
        g.fill(new RoundRectangle2D.Float(80,118,800,304,42,42));
        g.setColor(new Color(0x102C31));
        // Large icon with same corner treatment used in the store.
        int size=180;BufferedImage ico=image(size,true);
        Shape old=g.getClip();
        g.clip(new RoundRectangle2D.Float(119,180,size,size,46,46));g.drawImage(ico,119,180,null);g.setClip(old);
        g.setFont(new Font("DejaVu Sans",Font.BOLD,40));
        g.drawString("Yinli",350,230);
        g.setFont(new Font("DejaVu Sans",Font.PLAIN,25));
        g.setColor(new Color(0x365C58));g.drawString("QQ Music · Local Lyrics",352,267);
        g.setFont(new Font("DejaVu Sans",Font.PLAIN,19));
        g.setColor(new Color(0x5B7B76));g.drawString("SuperLyricX Plugin  /  v1.0.0",352,299);
        for(int i=0;i<3;i++){g.setPaint(new Color(0xCFE4DD));g.fill(new RoundRectangle2D.Float(352,321+i*21,244-i*42,9,9,9));}
        int[] sizes={96,64,40};int x=144;
        for(int n:sizes){BufferedImage small=image(n,true);Shape prev=g.getClip();g.setClip(new RoundRectangle2D.Float(x,408,n,n,Math.max(8,n*0.22f),Math.max(8,n*0.22f)));g.drawImage(small,x,408,null);g.setClip(prev);x+=n+42;}
        g.setColor(new Color(0x315854));g.setFont(new Font("DejaVu Sans",Font.PLAIN,17));g.drawString("512 × 512  /  transparent rounded variant included",528,461);
        g.dispose();ImageIO.write(board,"PNG",new File(dir,"preview.png"));
        System.out.println("rendered 512 + preview");
    }
}
