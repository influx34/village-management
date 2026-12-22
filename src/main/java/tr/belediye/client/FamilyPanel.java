package tr.belediye.client;

import static tr.belediye.client.DeskSkin.*;
import static tr.belediye.client.FamilyGraph.*;
import static tr.belediye.client.VillageLabels.tr;
import com.google.gson.JsonObject;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.util.Mth;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/** One family browser for the desk, citizen lists and in-world interactions. */
final class FamilyPanel {
    static final class View {
        String focus="";
        boolean kin=true,center;
        double scale,panX,panY;
        int w,h;
        void reveal(String id){focus=id;center=true;}
    }
    private final FamilyGraph family;
    private final FamilyLayout layout;
    private final JsonObject data;
    private final Map<String,String> kin=new HashMap<>();
    private final Font font=Minecraft.getInstance().font;
    private final Consumer<AbstractWidget> add;
    private final int width,height;
    private final View view;
    private String selected;
    private int x,y,w,h,top,bottom;
    private boolean tree,search;
    private Runnable back;
    private Consumer<String> open;
    private String held="",hover="";
    private boolean dragging,moved;
    private double downX,downY,originX,originY;
    private final ItemStack sapling=new ItemStack(Items.OAK_SAPLING);
    private final List<Line> lines=new ArrayList<>();
    private record Line(int y,String key,String value,String id){}
    private int end,scroll;
    private EditBox field;
    private Key up,down,details;
    private String notice="";
    FamilyPanel(JsonObject data,View state,int width,int height,Consumer<AbstractWidget> add){
        this.data=data;this.width=width;this.height=height;this.add=add;
        family=new FamilyGraph(data);
        layout=new FamilyLayout(family);
        view=state;
        if(!family.people.containsKey(view.focus))view.focus=family.people.keySet().stream().findFirst().orElse("");
        selected=view.focus;
    }
    private Key button(int x,int y,int w,int h,String label,Runnable action,boolean primary){
        Key b=new Key(x,y,w,h,label,action,primary);
        add.accept(b);return b;
    }
    private static int integer(JsonObject row,String key){return row!=null&&row.has(key)?row.get(key).getAsInt():0;}
    private static String name(JsonObject r){return str(r,"name");}
    private static String job(JsonObject row){
        if(row.has("legacy"))return tr("atlas.deceased");
        if(flag(row,"baby"))return tr("life.child");
        if(flag(row,"retired"))return tr("life.retired");
        String role=str(row,"roleId");return tr("role."+(role.isEmpty()?"none":role));
    }
    private static String trait(JsonObject row){
        String t=str(row,"trait");return t.isEmpty()?"":tr("town."+t);
    }
    private String relation(String id){
        return kin.computeIfAbsent(id,target->{
            String key=family.relation(selected,target);
            if(key.isEmpty()&&layout.connected(selected,target))key="marriage";
            if(key.startsWith("cousin_")&&!key.equals("cousin_child"))return tr("kin.degree",key.substring(7));
            return key.isEmpty()?"":tr("kin."+key);
        });
    }
    private static String join(String... fields){
        var out=new StringJoiner(" · ");for(String s:fields)if(!s.isBlank())out.add(s);return out.toString();
    }
    private static String stage(JsonObject row){return tr(flag(row,"baby")?"life.child":flag(row,"elder")?"life.elder":"life.adult");}
    private static String level(JsonObject row){
        int rank=integer(row,"level");
        return flag(row,"baby")||"none".equals(str(row,"roleId"))||rank<=0?"":tr("ui.level")+rank;
    }
    private void text(GuiGraphics g,String s,int x,int y,int max,int color){
        if(max>2)g.drawString(font,fit(font,s,max),x,y,color,false);
    }
    private void center(GuiGraphics g,String s,int x,int y,int color){
        g.drawString(font,s,x-font.width(s)/2,y,color,false);
    }
    void tree(Runnable back,Runnable find,Consumer<String> profile,Runnable refresh){
        this.back=back;this.open=profile;tree=true;
        w=Math.min(width-12,900);h=Math.min(height-12,600);x=(width-w)/2;y=(height-h)/2;
        int right=x+w;
        boolean narrow=w<455;
        top=y+(narrow?51:34);bottom=y+h-31;
        int toolbar=narrow?y+27:y+8;
        int fitW=Math.max(30,font.width(tr("atlas.fit"))+10);
        int findW=font.width(tr("town.find"))+12;
        int modeW=Math.max(font.width(tr("atlas.jobs")),font.width(tr("atlas.relations")))+10;
        int end=right-7;
        button(end-fitW,toolbar,fitW,18,tr("atlas.fit"),this::fitAll,true);
        end-=fitW+4;
        var plus=button(end-18,toolbar,18,18,"+",()->zoom(1.20,cx(),cy()),true);
        plus.setTooltip(Tooltip.create(Component.literal(tr("atlas.zoom_in"))));
        end-=51;
        var minus=button(end-18,toolbar,18,18,"−",()->zoom(1/1.20,cx(),cy()),true);
        minus.setTooltip(Tooltip.create(Component.literal(tr("atlas.zoom_out"))));
        end-=23;
        button(end-findW,toolbar,findW,18,tr("town.find"),find,true);
        end-=findW+5;
        modeW=Math.min(modeW,end-x-7);
        modeLeft=end-modeW;
        mode=button(modeLeft,toolbar,modeW,18,tr(view.kin?"atlas.jobs":"atlas.relations"),()->{
            view.kin=!view.kin;
            mode.setMessage(Component.literal(tr(view.kin?"atlas.jobs":"atlas.relations")));
        },true);
        scaleX=right-7-fitW-4-34;scaleY=toolbar+5;
        headerEnd=narrow?right-7:end-modeW-5;
        int fy=bottom+6,backW=Math.max(font.width(tr("ui.back"))+12,40);
        button(x+7,fy,backW,19,tr("ui.back"),back,false);
        int detailW=font.width(tr("town.details"))+16;
        details=button(right-detailW-7,fy,detailW,19,tr("town.details"),()->profile.accept(view.focus),true);
        details.active=!view.focus.isEmpty();
        infoLeft=x+7+backW+8;infoRight=right-detailW-14;
        if(refresh!=null&&w>=400){
            int rw=font.width(tr("ui.refresh"))+12;
            button(infoRight-rw,fy,rw,19,tr("ui.refresh"),refresh,false);infoRight-=rw+5;
        }
        boolean reveal=view.center;
        if(view.scale<=0||view.w!=w||view.h!=h)fitAll();
        view.w=w;view.h=h;
        if(reveal){
            var c=layout.cards.get(selected);
            if(c!=null){
                view.scale=Math.max(view.scale,1);
                view.panX=-(c.x()+FamilyLayout.W/2.0)*view.scale;
                view.panY=(layout.height/2.0-c.y()-FamilyLayout.H/2.0)*view.scale;clamp();
            }
            view.center=false;
        }
    }
    private int scaleX,scaleY,headerEnd,infoLeft,infoRight;
    private int modeLeft;
    private Key mode;
    private int cx(){return x+w/2;}
    private int cy(){return (top+bottom)/2;}
    private void fitAll(){
        view.scale=Math.max(.34,Math.min(1.35,Math.min((w-14.0)/Math.max(1,layout.width),(bottom-top-6.0)/Math.max(1,layout.height))));
        view.panX=view.panY=0;
    }
    private void clamp(){
        double boundX=Math.max(0,(layout.width*view.scale-w)*.5+40),boundY=Math.max(0,(layout.height*view.scale-(bottom-top))*.5+28);
        view.panX=Mth.clamp(view.panX,-boundX,boundX);view.panY=Mth.clamp(view.panY,-boundY,boundY);
    }
    private void zoom(double factor,double mx,double my){
        double next=Mth.clamp(view.scale*factor,.34,3.0),ratio=next/view.scale;
        view.panX=(mx-cx())*(1-ratio)+view.panX*ratio;
        view.panY=(my-cy())*(1-ratio)+view.panY*ratio;
        view.scale=next;clamp();
    }
    private static String roman(int n){
        return n<1||n>10?Integer.toString(n):List.of("I","II","III","IV","V","VI","VII","VIII","IX","X").get(n-1);
    }
    private static void heart(GuiGraphics g,int x,int y,boolean gray){
        int color=gray?0xff978879:0xffb8392c;
        for(int j=0;j<5;j++)g.fill(x-5+j,y-2+j*2,x+5-j,y+j*2,color);
        g.fill(x-4,y-4,x-1,y-2,color);g.fill(x+1,y-4,x+4,y-2,color);
        g.fill(x-3,y-3,x-1,y-1,gray?0xffc5bba5:0xffef8161);
    }
    private void board(GuiGraphics g){
        frame(g,x,y,w,h,top-y,h+y-bottom);
        g.renderItem(sapling,x+7,y+(w<455?4:8));
        text(g,tr("town.tree"),x+29,y+(w<455?8:6),headerEnd-x-29,IVORY);
        String title=str(data.getAsJsonObject("stats"),"townName");
        int living=data.has("family")?data.getAsJsonArray("family").size():family.people.size();
        String count=join(title,tr("atlas.count",living));
        int start=w<455?x+38+font.width(tr("town.tree")):x+29;
        text(g,count,start,y+(w<455?8:18),headerEnd-start,PALE);
        if(w<455&&modeLeft-x>=96)cardText(g,tr("atlas.drag"),x+9,scaleY,modeLeft-x-12,PALE);
        center(g,Math.round(view.scale*100)+"%",scaleX,scaleY,IVORY);
        var row=family.people.get(selected);
        if(row==null){center(g,tr("town.empty"),cx(),cy(),MUTED);return;}
        if(view.kin){
            String ref=tr("atlas.focus",name(row));
            int px=headerEnd-font.width(ref);
            if(px>=start+font.width(count)+10)text(g,ref,px,y+(w<455?8:18),font.width(ref),BRIGHT);
        }
        String summary=join(name(row),trait(row),row.has("death")?tr("atlas.deceased"):job(row),level(row));
        text(g,summary,infoLeft,bottom+11,infoRight-infoLeft,GREEN);
        g.enableScissor(x+2,top,x+w-2,bottom);
        var pose=g.pose();pose.pushPose();
        pose.translate(cx()+view.panX,cy()+view.panY,0);
        pose.scale((float)view.scale,(float)view.scale,1);
        pose.translate(0,-layout.height/2.0,0);
        for(var label:layout.labels){
            boolean gen=label.key().equals("generation");
            String s=gen?roman(label.count()):tr("atlas."+label.key(),label.count());
            if(!gen){
                int len=font.width(s)/2;
                g.fill(-layout.width/2+8,label.y()+4,-len-8,label.y()+5,0xffc4a572);
                g.fill(len+8,label.y()+4,layout.width/2-8,label.y()+5,0xffc4a572);
            }
            if(gen){
                var chosen=layout.cards.get(selected);
                boolean here=chosen!=null&&chosen.y()+11==label.y();
                int size=Math.max(22,font.width(s)+6);
                plate(g,label.x()-size/2,label.y()-4,size,16,here,false,false,true);
                center(g,s,label.x(),label.y(),here?BRIGHT:MUTED);
            }else center(g,s,label.x(),label.y(),GREEN);
        }
        for(var link:layout.links){
            int c=family.lineage(selected,link.child())&&family.lineage(selected,link.parent())?0xffce8526:0xffa27c49;
            int a=link.x1(),b=link.x2(),joint=link.y2()-15-link.lane()*5;
            g.fill(a-1,link.y1(),a+1,joint+1,c);
            g.fill(Math.min(a,b)-1,joint-1,Math.max(a,b)+1,joint+1,c);
            g.fill(b-1,joint,b+1,link.y2(),c);
            g.fill(a-3,joint-3,a+3,joint+3,c);g.fill(a-2,joint-2,a+2,joint+2,0xffffcf77);
        }
        for(var link:layout.hearts){
            g.fill(link.x()-11,link.y()-1,link.x()+11,link.y()+1,0xffa17a46);
            heart(g,link.x(),link.y()-1,family.dead(link.id())||family.dead(family.mate(link.id())));
        }
        for(var c:layout.cards.values()){
            double screenY=cy()+view.panY+(c.y()-layout.height/2.0)*view.scale;
            double screenX=cx()+view.panX+c.x()*view.scale;
            if(screenY>bottom+2||screenY+(FamilyLayout.H+3)*view.scale<top||screenX>x+w+2||screenX+(FamilyLayout.W+3)*view.scale<x)continue;
            drawCard(g,c);
        }
        pose.popPose();g.disableScissor();
        if(flag(data,"historyLimited"))text(g,tr("atlas.partial"),x+5,top+3,w-10,0xff963829);
    }
    private String caption(String id){
        String label=view.kin?relation(id):"";
        var r=family.people.get(id);
        if(label.isEmpty())label=family.dead(id)?tr("atlas.deceased"):job(r);
        return label;
    }
    private void cardText(GuiGraphics g,String s,int x,int y,int max,int color){
        int pixels=font.width(s);
        if(pixels<=max){text(g,s,x,y,max,color);return;}
        float scale=Math.max(.72f,(float)max/pixels);
        var pose=g.pose();pose.pushPose();pose.translate(x,y,0);pose.scale(scale,1,1);
        text(g,s,0,0,(int)Math.ceil(max/scale),color);pose.popPose();
    }
    private void drawCard(GuiGraphics g,FamilyLayout.Card c){
        boolean current=c.id().equals(selected),over=hover.equals(c.id()),spouse=family.mate(selected).equals(c.id());
        boolean press=!moved&&held.equals(c.id());
        int x=c.x(),y=c.y()+(press?1:0),w=FamilyLayout.W,h=FamilyLayout.H;
        var row=family.people.get(c.id());
        boolean dead=row.has("death");
        plate(g,x,y,w,h,current,over,press,!dead);
        if(current||spouse||over)g.renderOutline(x-1,y-1,w+2,h+2,current?0xff7b5529:0xffd3993c);
        if(current)g.renderOutline(x+1,y+1,w-2,h-2,BRIGHT);
        avatar(g,row,x+4,y+4,23);
        cardText(g,name(row),x+31,y+6,w-34,current?IVORY:dead?MUTED:INK);
        cardText(g,caption(c.id()),x+31,y+17,w-34,current?BRIGHT:dead?0xff807568:MUTED);
    }
    void modal(String id,boolean search,boolean hall,Runnable back,Consumer<String> open,Runnable reveal,Runnable marry,Consumer<EditBox> focus){
        this.search=search;this.back=back;this.open=open;
        if(!search&&family.people.containsKey(id))selected=id;
        var row=family.people.get(selected);
        w=Math.min(width-26,search?334:306);h=Math.min(height-20,search?306:344);
        x=(width-w)/2;y=(height-h)/2;
        top=y+(search?55:28);bottom=y+h-30;
        button(x+w-25,y+4,19,17,"×",back,true);
        button(x+9,bottom+6,46,18,tr("ui.back"),back,false);
        if(!search&&hall&&row!=null){
            int sz=Math.max(79,font.width(tr("atlas.show"))+12);
            button(x+w-sz-9,bottom+6,sz,18,tr("atlas.show"),reveal,true);
            if(!flag(row,"baby")&&!row.has("spouse")&&!row.has("death"))
                button(x+61,bottom+6,w-76-sz,18,tr("town.marry"),marry,false);
        }
        up=button(x+w-15,top+2,11,14,"▲",()->move(-34),false);
        down=button(x+w-15,bottom-18,11,14,"▼",()->move(34),false);
        if(search){
            field=new EditBox(font,x+16,y+36,w-32,12,Component.literal(tr("town.find")));
            field.setBordered(false);field.setTextColor(INK);
            field.setMaxLength(60);
            field.setHint(Component.literal(tr("atlas.find")));
            field.setResponder(this::results);
            add.accept(field);focus.accept(field);
            results("");
        } else {
            notice=VillageLabels.field(data,"notice");
            if(notice.isEmpty())notice=VillageLabels.field(data,"message");
            if(row!=null)profile(row);else paragraph(tr("town.empty"));
            move(0);
        }
    }
    private void paragraph(String s){
        if(s.isBlank())return;
        for(var line:font.getSplitter().splitLines(s,w-39,net.minecraft.network.chat.Style.EMPTY)){
            String value=line.getString();
            lines.add(new Line(end,"",value,""));end+=11;
        }
        end+=4;
    }
    private void fact(String key,String value){
        if(value.isBlank())return;
        lines.add(new Line(end,tr("atlas."+key),value,""));end+=15;
    }
    private void group(String title,Collection<String> ids){
        var valid=ids.stream().filter(family.people::containsKey).toList();
        if(valid.isEmpty())return;
        lines.add(new Line(end,"title",title,""));end+=15;
        for(var id:valid)relative(id,join(relation(id),job(family.people.get(id))));
    }
    private void relative(String id,String info){
        lines.add(new Line(end,"card",info,id));end+=31;
    }
    private void profile(JsonObject row){
        lines.add(new Line(1,"bio","",selected));end=46;
        if(!notice.isEmpty())paragraph(notice);
        if(flag(row,"legacy")){paragraph(tr("atlas.legacy"));return;}
        fact("trait",trait(row));
        if(!flag(row,"baby")){
            fact("status",tr(flag(row,"widowed")?"town.widowed":row.has("spouse")?"town.married":"town.single"));
            if(row.has("wedding"))fact("wedding",tr("town.day",str(row,"wedding")));
            fact("children",Integer.toString(Math.max(family.kids(selected).size(),integer(row,"births"))));
        }
        if(row.has("age")&&!row.has("death"))fact("age",flag(row,"baby")&&row.has("adultIn")?
              tr(integer(row,"adultIn")==1?"town.adult_tomorrow":"town.adult_in",integer(row,"adultIn")):
              flag(row,"baby")?stage(row):tr("town.days",integer(row,"age")));
        if(row.has("inDays")&&!row.has("death")){
            if(row.has("expecting"))fact("pregnancy",tr("town.wait_"+str(row,"expecting")));
            fact("family",tr("town.when",integer(row,"inDays")));
        }
        end+=5;
        if(row.has("trait"))paragraph(tr("town."+str(row,"trait")+"_info"));
        if(!family.mate(selected).isEmpty())group(tr("kin.spouse"),List.of(family.mate(selected)));
        else if(!str(row,"partner").isEmpty())paragraph(tr(flag(row,"widowed")?"town.widow":"town.partner",str(row,"partner")));
        var parents=family.parents(selected);
        group(tr("town.parents"),parents);
        if(parents.stream().noneMatch(family.people::containsKey)&&!str(row,"parents").isBlank())
            paragraph(join(tr("town.parents"),str(row,"parents")));
        group(tr("atlas.kids"),family.kids(selected));
        List<String> more=new ArrayList<>();
        for(String id:family.people.keySet()){
            if(id.equals(selected)||id.equals(family.mate(selected))||parents.contains(id)||family.kids(selected).contains(id))continue;
            if(!family.relation(selected,id).isBlank())more.add(id);
        }
        group(tr("atlas.extended"),more);
        if(lines.stream().noneMatch(l->l.key.equals("card"))&&str(row,"partner").isBlank()&&str(row,"parents").isBlank())
            paragraph(tr("atlas.empty"));
        if(flag(data,"historyLimited"))paragraph(tr("atlas.partial"));
        end+=5;
    }
    private static String normalize(String s){
        return java.text.Normalizer.normalize(s.replace('ı','i'),java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).strip();
    }
    private void results(String input){
        lines.clear();end=3;scroll=0;
        String q=normalize(input);
        var sorted=new ArrayList<>(family.people.keySet());
        sorted.sort(Comparator.comparing(id->name(family.people.get(id)),java.text.Collator.getInstance(VillageLabels.locale())));
        for(String id:sorted){
            var row=family.people.get(id);
            String partner=name(family.people.get(family.mate(id)));
            String s=join(relation(id),family.dead(id)?tr("atlas.deceased"):job(row),partner.isEmpty()?trait(row):tr("town.partner",partner));
            if(normalize(join(name(row),s)).contains(q))relative(id,s);
        }
        if(lines.isEmpty())paragraph(tr("town.empty"));
        move(0);
    }
    private int maxScroll(){return Math.max(0,end-bottom+top);}
    private void move(int dy){
        scroll=Mth.clamp(scroll+dy,0,maxScroll());
        up.visible=down.visible=maxScroll()>0;
        up.active=scroll>0;down.active=scroll<maxScroll();
    }
    private void sheet(GuiGraphics g){
        frame(g,x,y,w,h,25,30);
        text(g,tr(search?"town.find":"atlas.profile"),x+11,y+9,w-40,IVORY);
        if(search){
            g.fill(x+11,y+31,x+w-11,y+49,IVORY);
            g.renderOutline(x+11,y+31,w-22,18,field.isFocused()?GREEN:GOLD);
        }
        int l=x+11,r=x+w-(maxScroll()>0?21:11);
        if(maxScroll()>0){
            int track=bottom-top-40;
            int thumb=Math.max(7,track*(bottom-top)/end);
            int start=top+19+(track-thumb)*scroll/maxScroll();
            g.fill(r+10,top+19,r+13,bottom-21,0xffd3bd94);
            g.fill(r+9,start,r+14,start+thumb,0xff927545);
        }
        g.enableScissor(x+2,top,x+w-2,bottom);
        for(var line:lines){
            int yy=top+line.y-scroll;
            if(yy<top-46||yy>=bottom)continue;
            var row=family.people.get(line.id);
            switch(line.key){
                case "bio" -> {
                    avatar(g,row,l,yy+1,37);
                    String sub=row.has("death")?tr("atlas.died",str(row,"death")):join(job(row),level(row),flag(row,"baby")?"":stage(row));
                    var pose=g.pose();
                    pose.pushPose();pose.translate(l+45,yy+6,0);pose.scale(1.25f,1.25f,1);
                    text(g,name(row),0,0,(int)((r-l-45)/1.25),GREEN);pose.popPose();
                    text(g,sub,l+45,yy+23,r-l-45,MUTED);
                    g.fill(l,yy+42,r,yy+43,0xffc8a771);
                }
                case "title" -> {if(yy+12<bottom)text(g,line.value,l,yy+3,r-l,GREEN);}
                case "card" -> {
                    boolean hot=line.id.equals(hover),press=line.id.equals(held)&&!moved;
                    int cy=yy+(press?1:0);
                    plate(g,l,cy,r-l,26,hot,hot,press,!row.has("death"));
                    avatar(g,row,l+3,cy+3,20);
                    text(g,name(row),l+28,cy+4,r-l-45,hot?IVORY:INK);
                    text(g,line.value,l+28,cy+14,r-l-45,hot?PALE:MUTED);
                    text(g,"›",r-11,cy+9,9,hot?BRIGHT:MUTED);
                }
                case "" -> text(g,line.value,l,yy,r-l,MUTED);
                default -> {
                    text(g,line.key,l,yy+3,r-l,MUTED);
                    String val=fit(font,line.value,r-l-font.width(line.key)-8);
                    text(g,val,r-font.width(val),yy+3,r-l,INK);
                    g.fill(l,yy+13,r,yy+14,0xffdbc79f);
                }
            }
        }
        g.disableScissor();
    }
    private boolean inside(double mx,double my){return mx>=x&&mx<x+w&&my>=top&&my<bottom;}
    private String hit(double mx,double my){
        if(!inside(mx,my))return "";
        if(tree)return layout.hit((mx-cx()-view.panX)/view.scale,(my-cy()-view.panY)/view.scale+layout.height/2.0);
        if(mx<x+11||mx>x+w-(maxScroll()>0?21:11))return "";
        int pos=(int)(my-top+scroll);
        for(var line:lines)if(line.key.equals("card")&&pos>=line.y&&pos<line.y+26)return line.id;
        return "";
    }
    void draw(GuiGraphics g,int mx,int my){
        hover=hit(mx,my);
        if(tree)board(g);else sheet(g);
        if(!hover.isEmpty()&&!dragging){
            var row=family.people.get(hover);
            String detail=join(name(row),relation(hover),job(row),family.dead(hover)?tr("atlas.deceased"):"");
            if(!tree||font.width(name(row))>70||font.width(caption(hover))>70)
                g.renderTooltip(font,Component.literal(detail),mx,my);
        }
    }
    boolean click(double mx,double my){
        if(!tree&&(mx<x||mx>=x+w||my<y||my>=y+h)){back.run();return true;}
        if(!inside(mx,my))return false;
        if(!tree&&mx>x+w-19&&maxScroll()>0)return false;
        downX=mx;downY=my;originX=view.panX;originY=tree?view.panY:scroll;
        held=hit(mx,my);dragging=true;moved=false;return true;
    }
    boolean drag(double mx,double my){
        if(!dragging)return false;
        if(Math.abs(mx-downX)+Math.abs(my-downY)>2)moved=true;
        if(moved){
            if(tree){view.panX=originX+mx-downX;view.panY=originY+my-downY;clamp();}
            else move((int)(originY+downY-my)-scroll);
        }
        return true;
    }
    boolean release(double mx,double my){
        if(!dragging)return false;
        dragging=false;
        String id=held;held="";
        if(!moved&&!id.isEmpty()&&id.equals(hit(mx,my))){
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK,1f));
            if(!tree||selected.equals(id))open.accept(id);
            else {view.focus=selected=id;kin.clear();}
        }
        return true;
    }
    boolean scroll(double mx,double my,double delta){
        if(!inside(mx,my)||delta==0)return false;
        if(tree)zoom(Math.pow(1.15,delta),mx,my);
        else move((int)-Math.copySign(Math.max(1,Math.round(Math.abs(delta)*26)),delta));
        return true;
    }
    void tick(){if(field!=null)field.tick();}
}
