package enchantguide.client;

import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.lwjgl.glfw.GLFW;

/** An open book: search and list on the left page, the chosen enchantment on the right page. */
final class GuideScreen extends Screen {
    private static final int INK=0xFF3A2918,SOFT=0xFF7A6248,HEAD=0xFF6B3A1E,CURSE=0xFFB3261E,GOLD=0xFF9A6A00,LINK=0xFF2F4F9E,OFF=0xFFA8977C,
        COVER=0xFF4A2F6E,PAGE=0xFFF4E8CC,LINE=0xFFD9C7A0,HOVER=0x30A07840,CHOSEN=0x60C79A4A,ROW=12;
    // What was open last time, so the book opens on the same page again.
    private static String lastId,lastSearch="",lastMod,lastType;

    private enum Pick { NONE,MOD,TYPE,ITEM }
    private record Hit(int x,int y,int w,int h,Runnable click,List<Component> tip,ItemStack item) {
        boolean over(double mx,double my) { return mx>=x && mx<x+w && my>=y && my<y+h; }
    }
    private interface Drawer { void draw(GuiGraphics g,int x,int y); }
    private record Block(int height,Drawer drawer) {}
    private record Option(String label,ItemStack icon,boolean chosen,Runnable pick) {}

    private final List<Entry> all;
    private List<Entry> shown=List.of();
    private final List<Block> page=new ArrayList<>();
    private final List<Hit> hits=new ArrayList<>();
    private final Deque<Optional<Entry>> history=new ArrayDeque<>();
    private Entry chosen;
    private ItemStack filterItem=ItemStack.EMPTY;
    private Pick pick=Pick.NONE;
    private List<Option> options=List.of();
    private EditBox search;
    private int left,top,wide,high,split,listTop,listBottom,pageTop,pageBottom,textWidth;
    private int listScroll,pageScroll,pageHeight,itemPage,dragging,mouseX,mouseY;
    private int clipX,clipY,clipRight,clipBottom;

    GuideScreen() {
        super(Component.translatable("item.enchantguide.guide"));
        all=Entry.all();
        for(Entry e:all) if(e.id.toString().equals(lastId)) chosen=e;
    }
    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        wide=Math.min(width-12,440); high=Math.min(height-12,264);
        left=(width-wide)/2; top=(height-high)/2;
        split=left+Mth.clamp(wide*36/100,110,150);
        listTop=top+42; listBottom=top+high-18;
        pageTop=top+22; pageBottom=top+high-8;
        textWidth=left+wide-16-(split+10);
        String text=search==null ? lastSearch : search.getValue();
        search=new EditBox(font,left+8,top+8,split-left-16,14,Component.literal(Texts.ui("search")));
        search.setMaxLength(60);
        search.setValue(text);
        search.setHint(Component.literal(Texts.ui("search")));
        search.setResponder(s -> { closePicker(); filter(); });
        addRenderableWidget(search);
        setInitialFocus(search);
        filter(); reveal(); write();
    }
    @Override public void tick() { search.tick(); }
    @Override public void removed() {
        lastId=chosen==null ? null : chosen.id.toString();
        lastSearch=search==null ? "" : search.getValue();
    }

    // ------------------------------------------------------------ list
    private void filter() {
        String[] words=Texts.plain(search.getValue()).trim().split("\\s+");
        if(words.length==1 && words[0].isEmpty()) words=new String[0];
        var scores=new HashMap<Entry,Integer>();
        for(Entry e:all) {
            if(lastMod!=null && !e.mod.equals(lastMod) || lastType!=null && !e.types.contains(lastType)) continue;
            if(!filterItem.isEmpty() && (e.off() || !e.on(filterItem))) continue;
            int score=e.match(words);
            if(score>=0) scores.put(e,score);
        }
        shown=scores.keySet().stream().sorted(Comparator.<Entry>comparingInt(scores::get).thenComparing(e -> Texts.plain(e.name())).thenComparing(e -> e.id.toString())).toList();
        listScroll=0;
    }
    private int rows() { return (listBottom-listTop)/ROW; }
    private int rowCount() { return pick==Pick.NONE ? shown.size() : options.size(); }
    private void scrollList(int to) { listScroll=Mth.clamp(to,0,Math.max(0,rowCount()-rows())); }
    private void scrollPage(int to) { pageScroll=Mth.clamp(to,0,Math.max(0,pageHeight-(pageBottom-pageTop))); }
    private void reveal() {
        int at=shown.indexOf(chosen);
        if(at>=0 && (at<listScroll || at>=listScroll+rows())) scrollList(at-rows()/2);
    }
    /** Opens a page; null is the help page. */
    private void show(Entry e,boolean remember) {
        if(e==chosen) return;
        if(remember) history.push(Optional.ofNullable(chosen));
        chosen=e;
        pageScroll=0; itemPage=0;
        reveal(); write();
    }

    // ------------------------------------------------------------ pickers
    private void openPicker(Pick kind) {
        if(pick==kind) { closePicker(); return; }
        pick=kind;
        var list=new ArrayList<Option>();
        switch(kind) {
            case MOD -> {
                list.add(new Option(Texts.ui("all_mods"),ItemStack.EMPTY,lastMod==null,() -> lastMod=null));
                var counts=new TreeMap<String,Integer>(String.CASE_INSENSITIVE_ORDER);
                for(Entry e:all) counts.merge(e.mod,1,Integer::sum);
                counts.forEach((mod,n) -> list.add(new Option(mod+" ("+n+")",ItemStack.EMPTY,mod.equals(lastMod),() -> lastMod=mod)));
            }
            case TYPE -> {
                list.add(new Option(Texts.ui("all_types"),ItemStack.EMPTY,lastType==null,() -> lastType=null));
                var types=new ArrayList<>(Entry.TYPES.keySet());
                types.addAll(List.of("special","curse","treasure","off"));
                for(String type:types) {
                    long n=all.stream().filter(e -> e.types.contains(type)).count();
                    if(n>0) list.add(new Option(Texts.ui("type."+type)+" ("+n+")",ItemStack.EMPTY,type.equals(lastType),() -> lastType=type));
                }
            }
            case ITEM -> {
                var player=minecraft.player;
                if(player!=null) for(int i=0;i<player.getInventory().getContainerSize();i++) {
                    ItemStack stack=player.getInventory().getItem(i);
                    if(stack.isEmpty() || all.stream().noneMatch(e -> !e.off() && e.on(stack))) continue;
                    list.add(new Option(stack.getHoverName().getString(),stack,false,() -> { filterItem=stack.copy(); write(); }));
                }
            }
            default -> {}
        }
        options=list;
        listScroll=0;
    }
    private void closePicker() { pick=Pick.NONE; options=List.of(); listScroll=0; }

    // ------------------------------------------------------------ right page
    private void write() {
        page.clear();
        if(chosen==null) writeHelp(); else writeEntry(chosen);
        pageHeight=page.stream().mapToInt(Block::height).sum();
        scrollPage(pageScroll);
    }
    private void gap(int height) { page.add(new Block(height,(g,x,y) -> {})); }
    private void text(String s,int color) { text(s,color,0); }
    private void text(String s,int color,int indent) {
        for(FormattedCharSequence line:font.split(Component.literal(s),textWidth-indent))
            page.add(new Block(10,(g,x,y) -> g.drawString(font,line,x+indent,y,color,false)));
    }
    private void title(String s,int color) {
        for(FormattedCharSequence line:font.split(Component.literal(s),textWidth*2/3)) page.add(new Block(15,(g,x,y) -> {
            g.pose().pushPose();
            g.pose().translate(x,y,0); g.pose().scale(1.5f,1.5f,1);
            g.drawString(font,line,0,0,color,false);
            g.pose().popPose();
        }));
    }
    private void heading(String s) {
        gap(7);
        page.add(new Block(13,(g,x,y) -> {
            g.drawString(font,Component.literal(s).withStyle(style -> style.withBold(true)),x,y,HEAD,false);
            g.fill(x,y+10,x+textWidth,y+11,LINE);
        }));
    }
    /** A label at the left and wrapped text beside it. */
    private void labelled(String label,String s,int indent) {
        var lines=font.split(Component.literal(s),textWidth-indent);
        for(int i=0;i<lines.size();i++) {
            var line=lines.get(i); boolean first=i==0;
            page.add(new Block(10,(g,x,y) -> {
                if(first) g.drawString(font,label,x,y,HEAD,false);
                g.drawString(font,line,x+indent,y,INK,false);
            }));
        }
        gap(2);
    }
    private void writeHelp() {
        title(Texts.ui("title"),INK);
        gap(3);
        for(int i=1;i<=6;i++) {
            heading(Texts.ui("help."+i+".title"));
            text(Texts.ui("help."+i+".text"),INK);
        }
    }
    private void writeEntry(Entry e) {
        var ench=e.enchantment;
        title(e.name(),e.off() ? OFF : ench.isCurse() ? CURSE : ench.isTreasureOnly() ? GOLD : INK);
        var facts=new ArrayList<>(List.of(e.mod,Texts.ui("rarity."+ench.getRarity().name().toLowerCase(Locale.ROOT))));
        if(!e.off()) facts.add(Texts.ui("max",Texts.roman(e.max)));
        text(String.join(" · ",facts),SOFT);
        if(ench.isCurse()) text(Texts.ui("type.curse"),CURSE);
        gap(4);
        if(e.off()) { text(Texts.ui("off"),CURSE); gap(3); }
        text(e.about(),INK);
        for(String note:e.notes()) { gap(3); text(note,SOFT); }
        if(!filterItem.isEmpty()) {
            int has=EnchantmentHelper.getTagEnchantmentLevel(ench,filterItem);
            if(has>0) { gap(3); text(Texts.ui("has",Texts.roman(has)),LINK); }
        }
        if(!e.off()) {
            if(e.max==1 && !e.hasLevelTexts()) { gap(3); text(Texts.ui("single"),SOFT); }
            else {
                heading(Texts.ui("levels"));
                // Guard against mods that register hundreds of levels.
                for(int i=1;i<=Math.min(e.max,30);i++) labelled(Texts.roman(i),e.level(i),24);
            }
            heading(Texts.ui("get"));
            boolean table=!ench.isTreasureOnly() && ench.isDiscoverable();
            text(Texts.ui(ench.isTreasureOnly() ? "get.treasure" : table ? "get.table" : "get.no_table"),INK);
            text(Texts.ui(ench.isTradeable() && ench.isAllowedOnBooks() ? "get.trade" : "get.no_trade"),INK);
            if(!ench.isAllowedOnBooks()) text(Texts.ui("get.no_book"),INK);
            if(e.max>1 || table) writeUpgrade(e,table);
        }
        writeItems(e);
        if(!e.off()) writeClashes(e);
        gap(6);
        text(e.id.toString(),OFF);
    }
    private void writeUpgrade(Entry e,boolean table) {
        var ench=e.enchantment;
        heading(Texts.ui("upgrade"));
        if(e.max>1) { text(Texts.ui("upgrade.text",Texts.roman(e.max)),INK); gap(3); }
        for(int i=1;i<=Math.min(e.max,30);i++) {
            var parts=new ArrayList<String>();
            if(e.max>1 && ench.isAllowedOnBooks()) parts.add(i==1 ? Texts.ui("upgrade.book") : Texts.ui("upgrade.books",1L<<(i-1)));
            if(table) parts.add(Texts.ui("upgrade.power",ench.getMinCost(i),ench.getMaxCost(i)));
            if(!parts.isEmpty()) labelled(Texts.roman(i),String.join(", ",parts),24);
        }
        text(Texts.ui("upgrade.cost",Math.max(1,e.price()/2),e.price()),SOFT);
    }
    private void writeItems(Entry e) {
        heading(Texts.ui("fits"));
        var items=e.fits();
        if(items.isEmpty()) { text(Texts.ui("fits.none"),INK); return; }
        int columns=Math.max(1,textWidth/18),perPage=columns*3,pages=(items.size()+perPage-1)/perPage;
        itemPage=Math.floorMod(itemPage,pages);
        var part=items.subList(itemPage*perPage,Math.min(items.size(),(itemPage+1)*perPage));
        for(int from=0;from<part.size();from+=columns) {
            var row=part.subList(from,Math.min(part.size(),from+columns));
            page.add(new Block(18,(g,x,y) -> {
                for(int i=0;i<row.size();i++) {
                    g.renderItem(row.get(i),x+i*18,y);
                    hit(x+i*18,y,17,17,null,null,row.get(i));
                }
            }));
        }
        String count=items.size()==1 ? Texts.ui("fits.one") : Texts.ui("fits.count",items.size());
        gap(2);
        if(pages==1) { text(count,SOFT); return; }
        // Fill up the last page so the buttons stay in the same place.
        gap((3-(part.size()+columns-1)/columns)*18);
        page.add(new Block(12,(g,x,y) -> {
            int at=button(g,x,y-2,"<",() -> { itemPage--; write(); },null);
            at=button(g,at+3,y-2,">",() -> { itemPage++; write(); },null);
            g.drawString(font,count+" · "+Texts.ui("page",itemPage+1,pages),at+5,y,SOFT,false);
        }));
    }
    private void writeClashes(Entry e) {
        heading(Texts.ui("clash"));
        var list=e.clashes(all);
        if(list.isEmpty()) { text(Texts.ui("clash.none"),INK); return; }
        for(Entry other:list) {
            String s=font.plainSubstrByWidth(other.name(),textWidth-10);
            page.add(new Block(11,(g,x,y) -> {
                boolean over=hit(x,y-1,font.width(s)+10,11,() -> show(other,true),null,null);
                g.drawString(font,"›",x+2,y,LINK,false);
                g.drawString(font,s,x+10,y,LINK,false);
                if(over) g.fill(x+10,y+9,x+10+font.width(s),y+10,LINK);
            }));
        }
    }

    // ------------------------------------------------------------ drawing
    private boolean hit(int x,int y,int w,int h,Runnable click,List<Component> tip,ItemStack item) {
        int x1=Math.max(x,clipX),y1=Math.max(y,clipY),x2=Math.min(x+w,clipRight),y2=Math.min(y+h,clipBottom);
        if(x2<=x1 || y2<=y1) return false;
        Hit hit=new Hit(x1,y1,x2-x1,y2-y1,click,tip,item);
        hits.add(hit);
        return hit.over(mouseX,mouseY);
    }
    private void clip(int x1,int y1,int x2,int y2) { clipX=x1; clipY=y1; clipRight=x2; clipBottom=y2; }
    /** Draws a small button and returns its right edge. */
    private int button(GuiGraphics g,int x,int y,String label,Runnable click,String tip) {
        return button(g,x,y,font.width(label)+8,label,false,click,tip);
    }
    private int button(GuiGraphics g,int x,int y,int w,String label,boolean active,Runnable click,String tip) {
        boolean over=hit(x,y,w,12,click,tip==null ? null : List.of(Component.literal(tip)),null);
        g.fill(x,y,x+w,y+12,active ? 0xFF7A5230 : 0xFFB79A6A);
        g.fill(x+1,y+1,x+w-1,y+11,active ? 0xFFF9D98C : over ? 0xFFFFF6DD : 0xFFE9D7AE);
        String s=font.width(label)<=w-4 ? label : font.plainSubstrByWidth(label,w-8)+"…";
        g.drawString(font,s,x+(w-font.width(s))/2+(w-font.width(s))%2,y+2,INK,false);
        return x+w;
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        mouseX=mx; mouseY=my;
        hits.clear();
        clip(0,0,width,height);
        renderBackground(g);
        g.fill(left-3,top-3,left+wide+3,top+high+3,0xFF2A1840);
        g.fill(left-2,top-2,left+wide+2,top+high+2,COVER);
        g.fill(left+2,top+2,left+wide-2,top+high-2,PAGE);
        g.fillGradient(split-1,top+2,split+5,top+high-2,0x50604020,0x50604020);
        g.fill(split+1,top+2,split+2,top+high-2,0x80503018);

        int x=left+8,room=split-left-16,part=(room-4)/3;
        button(g,x,top+26,part,lastMod==null ? Texts.ui("all_mods") : lastMod,lastMod!=null || pick==Pick.MOD,() -> openPicker(Pick.MOD),lastMod==null ? Texts.ui("tip.mod") : lastMod);
        String type=Texts.ui(lastType==null ? "all_types" : "type."+lastType);
        button(g,x+part+2,top+26,part,type,lastType!=null || pick==Pick.TYPE,() -> openPicker(Pick.TYPE),lastType==null ? Texts.ui("tip.type") : type);
        button(g,x+2*part+4,top+26,room-2*part-4,Texts.ui("any_item"),!filterItem.isEmpty() || pick==Pick.ITEM,this::clickItem,
            filterItem.isEmpty() ? Texts.ui("tip.item") : filterItem.getHoverName().getString()+" - "+Texts.ui("tip.item_clear"));

        int right=left+wide-8;
        button(g,right-20,top+6,20,Texts.italian() ? "IT" : "EN",false,this::switchLanguage,Texts.ui("tip.lang"));
        button(g,right-34,top+6,12,"?",chosen==null,() -> show(null,true),Texts.ui("tip.help"));
        if(!history.isEmpty()) button(g,right-48,top+6,12,"<",false,this::back,Texts.ui("tip.back"));

        drawList(g);
        g.drawString(font,Texts.ui("count",shown.size(),all.size()),left+8,top+high-13,SOFT,false);
        drawPage(g);
        clip(0,0,width,height);
        super.render(g,mx,my,partial);
        for(int i=hits.size()-1;i>=0;i--) if(hits.get(i).over(mx,my)) {
            Hit hit=hits.get(i);
            if(hit.item!=null) g.renderTooltip(font,hit.item,mx,my);
            else if(hit.tip!=null) g.renderTooltip(font,hit.tip.stream().flatMap(c -> font.split(c,190).stream()).toList(),mx,my);
            break;
        }
    }
    private void drawList(GuiGraphics g) {
        int x=left+6,end=split-8;
        clip(x,listTop,end,listBottom);
        g.enableScissor(x,listTop,end,listBottom);
        int count=rowCount();
        if(count==0) {
            int y=listTop+4;
            for(var line:font.split(Component.literal(Texts.ui(pick==Pick.ITEM ? "no_items" : "none")),end-x-6)) { g.drawString(font,line,x+3,y,SOFT,false); y+=10; }
        }
        for(int i=0;i<rows() && i+listScroll<count;i++) {
            int y=listTop+i*ROW,at=i+listScroll;
            if(pick==Pick.NONE) {
                Entry e=shown.get(at);
                boolean over=hit(x,y,end-x,ROW,() -> show(e,true),null,null);
                if(e==chosen || over) g.fill(x,y,end,y+ROW,e==chosen ? CHOSEN : HOVER);
                String level=e.off() ? "-" : Texts.roman(e.max);
                g.drawString(font,level,end-3-font.width(level),y+2,SOFT,false);
                int color=e.off() ? OFF : e.enchantment.isCurse() ? CURSE : e.enchantment.isTreasureOnly() ? GOLD : INK;
                short_(g,e.name(),x+3,y+2,end-x-10-font.width(level),color);
            } else {
                Option option=options.get(at);
                boolean over=hit(x,y,end-x,ROW,() -> { option.pick.run(); closePicker(); filter(); reveal(); },null,option.icon.isEmpty() ? null : option.icon);
                if(option.chosen || over) g.fill(x,y,end,y+ROW,option.chosen ? CHOSEN : HOVER);
                int shift=0;
                if(!option.icon.isEmpty()) {
                    g.pose().pushPose();
                    g.pose().translate(x+2,y,0); g.pose().scale(.75f,.75f,.75f);
                    g.renderItem(option.icon,0,0);
                    g.pose().popPose();
                    shift=14;
                }
                short_(g,option.label,x+3+shift,y+2,end-x-6-shift,INK);
            }
        }
        g.disableScissor();
        bar(g,end+1,listTop,listBottom,listScroll,rows(),count);
    }
    private void short_(GuiGraphics g,String s,int x,int y,int room,int color) {
        g.drawString(font,font.width(s)<=room ? s : font.plainSubstrByWidth(s,room-6)+"…",x,y,color,false);
    }
    private void drawPage(GuiGraphics g) {
        int x=split+10,end=left+wide-8;
        clip(x,pageTop,end-6,pageBottom);
        g.enableScissor(x,pageTop,end-6,pageBottom);
        int y=pageTop-pageScroll;
        for(Block block:page) {
            if(y+block.height>pageTop && y<pageBottom) block.drawer.draw(g,x,y);
            y+=block.height;
        }
        g.disableScissor();
        bar(g,end-4,pageTop,pageBottom,pageScroll,pageBottom-pageTop,pageHeight);
    }
    private void bar(GuiGraphics g,int x,int y1,int y2,int at,int visible,int total) {
        if(total<=visible) return;
        int room=y2-y1,size=Math.max(12,room*visible/total),y=y1+(room-size)*at/(total-visible);
        g.fill(x,y1,x+4,y2,0x30604020);
        g.fill(x,y,x+4,y+size,0xFF9A7A4C);
    }

    // ------------------------------------------------------------ input
    private void clickItem() {
        if(filterItem.isEmpty()) { openPicker(Pick.ITEM); return; }
        filterItem=ItemStack.EMPTY;
        closePicker(); filter(); reveal(); write();
    }
    private void switchLanguage() {
        Texts.toggle();
        closePicker();
        rebuildWidgets();
    }
    private void back() {
        if(!history.isEmpty()) show(history.pop().orElse(null),false);
    }
    private void drag(double my) {
        int y1=dragging==1 ? listTop : pageTop,y2=dragging==1 ? listBottom : pageBottom;
        int visible=dragging==1 ? rows() : y2-y1,total=dragging==1 ? rowCount() : pageHeight;
        int size=Math.max(12,(y2-y1)*visible/Math.max(1,total));
        int to=(int)Math.round((my-y1-size/2.0)*(total-visible)/Math.max(1,y2-y1-size));
        if(dragging==1) scrollList(to); else scrollPage(to);
    }
    @Override public boolean mouseClicked(double mx,double my,int button) {
        if(button==GLFW.GLFW_MOUSE_BUTTON_4) { back(); return true; }
        if(button==0) {
            dragging=mx>=split-8 && mx<split-1 && my>=listTop && my<listBottom && rowCount()>rows() ? 1
                : mx>=left+wide-13 && mx<left+wide-2 && my>=pageTop && my<pageBottom && pageHeight>pageBottom-pageTop ? 2 : 0;
            if(dragging!=0) { drag(my); return true; }
            for(int i=hits.size()-1;i>=0;i--) if(hits.get(i).over(mx,my)) {
                Runnable click=hits.get(i).click;
                if(click==null) return true;
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK,1));
                click.run();
                return true;
            }
        }
        if(button==1 && search.isMouseOver(mx,my)) { search.setValue(""); return true; }
        return super.mouseClicked(mx,my,button);
    }
    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy) {
        if(dragging!=0) { drag(my); return true; }
        return super.mouseDragged(mx,my,button,dx,dy);
    }
    @Override public boolean mouseReleased(double mx,double my,int button) { dragging=0; return super.mouseReleased(mx,my,button); }
    @Override public boolean mouseScrolled(double mx,double my,double amount) {
        int step=(int)Math.signum(amount);
        if(mx<split) scrollList(listScroll-step*3); else scrollPage(pageScroll-step*24);
        return true;
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        switch(key) {
            case GLFW.GLFW_KEY_ESCAPE -> { if(pick!=Pick.NONE) { closePicker(); return true; } }
            case GLFW.GLFW_KEY_DOWN,GLFW.GLFW_KEY_UP -> {
                if(pick==Pick.NONE && !shown.isEmpty()) {
                    int at=shown.indexOf(chosen)+(key==GLFW.GLFW_KEY_DOWN ? 1 : -1);
                    show(shown.get(Mth.clamp(at,0,shown.size()-1)),false);
                }
                return true;
            }
            case GLFW.GLFW_KEY_ENTER,GLFW.GLFW_KEY_KP_ENTER -> { if(pick==Pick.NONE && !shown.isEmpty()) show(shown.get(0),true); return true; }
            case GLFW.GLFW_KEY_PAGE_DOWN -> { scrollPage(pageScroll+(pageBottom-pageTop)*3/4); return true; }
            case GLFW.GLFW_KEY_PAGE_UP -> { scrollPage(pageScroll-(pageBottom-pageTop)*3/4); return true; }
            case GLFW.GLFW_KEY_F -> { if(hasControlDown()) { setFocused(search); search.moveCursorToEnd(); return true; } }
            default -> {}
        }
        return super.keyPressed(key,scan,modifiers);
    }
}
