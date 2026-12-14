package tr.belediye.client;

import java.io.IOException;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import tr.belediye.Belediye;

/** Dye the green cloth of the active resource pack's profession overlay, retaining its alpha and folds. */
public final class JobRobe extends SimpleTexture {
    public static final ResourceLocation ORIGINAL=new ResourceLocation("minecraft","textures/entity/villager/profession/nitwit.png");
    private static final Map<String,JobRobe> ROBES=Map.of(
            "fisherman",new JobRobe("fisherman",0x468CE9),
            "farmer",new JobRobe("farmer",0xF6CC44),
            "miner",new JobRobe("miner",0x353941),
            "lumberjack",new JobRobe("lumberjack",0x976039),
            "merchant",new JobRobe("merchant",0xA4DC73),
            "shepherd",new JobRobe("shepherd",0xF2F1EB),
            "librarian",new JobRobe("librarian",0xAB70DB));
    private final ResourceLocation dyed;
    private final int color;
    private JobRobe(String role,int color) {
        super(ORIGINAL);
        dyed=Belediye.id("textures/entity/villager/"+role+".png");
        this.color=color;
    }
    public static ResourceLocation forRole(String role,ResourceLocation original) {
        var robe=ROBES.get(role);
        if (robe==null || !ORIGINAL.equals(original)) return original;
        var textures=Minecraft.getInstance().getTextureManager();
        if(textures.getTexture(robe.dyed,null)==null) textures.register(robe.dyed,robe);
        return robe.dyed;
    }
    @Override protected TextureImage getTextureImage(ResourceManager resources) {
        TextureImage source=super.getTextureImage(resources);
        try {
            var image=source.getImage();
            for(int y=0;y<image.getHeight();y++) for(int x=0;x<image.getWidth();x++) {
                int pixel=image.getPixelRGBA(x,y); // NativeImage stores channels as ABGR.
                int green=pixel>>>8&255;
                if((pixel>>>24)==0 || green<=(pixel&255) || green<=(pixel>>>16&255)) continue;
                int red=dye(color>>>16,green), g=dye(color>>>8&255,green), blue=dye(color&255,green);
                image.setPixelRGBA(x,y,(pixel&0xff000000)|(blue<<16)|(g<<8)|red);
            }
        } catch(IOException error) {
            source.close();
            return new TextureImage(error);
        }
        return source;
    }
    // The brightest thread on the standard nitwit robe has green intensity 116.
    private static int dye(int color,int light) {return Math.min(255,(color*light+58)/116);}
}
