package enchantguide.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

/** One enchantment. Everything except the texts is read from the running game. */
final class Entry {
    /** Kinds of items for the filter, each with one item that stands for it. */
    static final Map<String,List<Item>> TYPES=new LinkedHashMap<>();
    static {
        TYPES.put("sword",List.of(Items.DIAMOND_SWORD)); TYPES.put("axe",List.of(Items.DIAMOND_AXE));
        TYPES.put("tool",List.of(Items.DIAMOND_PICKAXE,Items.DIAMOND_SHOVEL,Items.DIAMOND_HOE));
        TYPES.put("bow",List.of(Items.BOW)); TYPES.put("crossbow",List.of(Items.CROSSBOW));
        TYPES.put("trident",List.of(Items.TRIDENT)); TYPES.put("shield",List.of(Items.SHIELD));
        TYPES.put("helmet",List.of(Items.DIAMOND_HELMET)); TYPES.put("chest",List.of(Items.DIAMOND_CHESTPLATE));
        TYPES.put("legs",List.of(Items.DIAMOND_LEGGINGS)); TYPES.put("boots",List.of(Items.DIAMOND_BOOTS));
        TYPES.put("elytra",List.of(Items.ELYTRA)); TYPES.put("rod",List.of(Items.FISHING_ROD));
        TYPES.put("horse",List.of(Items.DIAMOND_HORSE_ARMOR));
    }
    private static List<ItemStack> everything;

    final Enchantment enchantment;
    final ResourceLocation id;
    final String mod,key;
    final int max;
    final Set<String> types=new LinkedHashSet<>();
    private List<ItemStack> fits;
    private String nameEn,nameIt,rest;

    private Entry(ResourceLocation id,Enchantment enchantment) {
        this.id=id; this.enchantment=enchantment; max=enchantment.getMaxLevel();
        key="enchantguide.e."+id.getNamespace()+"."+id.getPath();
        mod=id.getNamespace().equals("minecraft") ? "Minecraft"
            : ModList.get().getModContainerById(id.getNamespace()).map(m -> m.getModInfo().getDisplayName()).orElse(id.getNamespace());
        TYPES.forEach((type,items) -> { for(Item item:items) if(on(new ItemStack(item))) types.add(type); });
        if(types.isEmpty()) types.add("special");
        if(enchantment.isCurse()) types.add("curse");
        if(enchantment.isTreasureOnly()) types.add("treasure");
        if(off()) types.add("off");
    }
    static List<Entry> all() {
        var list=new ArrayList<Entry>();
        for(var e:ForgeRegistries.ENCHANTMENTS.getEntries()) list.add(new Entry(e.getKey().location(),e.getValue()));
        return list;
    }
    boolean off() { return max<=0; }
    boolean on(ItemStack stack) {
        try { return enchantment.canEnchant(stack); } catch(RuntimeException e) { return false; }
    }
    /** All items of the game that can carry it. Slow the first time, so only for the open page. */
    List<ItemStack> fits() {
        if(everything==null) {
            everything=new ArrayList<>();
            for(Item item:ForgeRegistries.ITEMS) if(item!=Items.AIR && item!=Items.BOOK && item!=Items.ENCHANTED_BOOK) try { everything.add(new ItemStack(item)); } catch(RuntimeException ignored) {}
        }
        if(fits==null) fits=everything.stream().filter(this::on).toList();
        return fits;
    }
    List<Entry> clashes(List<Entry> all) {
        var list=new ArrayList<Entry>();
        for(Entry e:all) if(e!=this && !e.off() && !works(e)) list.add(e);
        list.sort(Comparator.comparing(Entry::name));
        return list;
    }
    private boolean works(Entry other) {
        try { return enchantment.isCompatibleWith(other.enchantment); } catch(RuntimeException e) { return true; }
    }
    String name() {
        String s=Texts.find(enchantment.getDescriptionId());
        return s!=null ? s : id.getPath().replace('_',' ');
    }
    String about() {
        String s=Texts.find(key);
        for(String end:new String[]{".desc",".description"}) if(s==null) s=Texts.find(enchantment.getDescriptionId()+end);
        return s!=null ? s : Texts.ui("no_text");
    }
    List<String> notes() {
        var list=new ArrayList<String>();
        for(var info:ModList.get().getMods()) {
            String s=Texts.find(key+".if."+info.getModId());
            if(s!=null) list.add(s);
        }
        return list;
    }
    /** What one level does: our own text, else what the game can calculate. */
    String level(int level) {
        String s=Texts.find(key+"."+level);
        if(s!=null) return s;
        var parts=new ArrayList<String>();
        try {
            float base=enchantment.getDamageBonus(level,MobType.UNDEFINED);
            if(base>0) parts.add(Texts.ui("auto.damage",Texts.number(base)));
            damage(parts,"auto.undead",level,MobType.UNDEAD,base);
            damage(parts,"auto.arthropod",level,MobType.ARTHROPOD,base);
            damage(parts,"auto.water",level,MobType.WATER,base);
            var world=Minecraft.getInstance().level;
            if(world!=null) {
                DamageSource hit=world.damageSources().generic();
                int points=enchantment.getDamageProtection(level,hit);
                if(points>0) parts.add(Texts.ui("auto.protection",Math.min(80,points*4)));
            }
        } catch(RuntimeException ignored) {}
        if(!parts.isEmpty()) return String.join(", ",parts);
        return Texts.ui(level==1 ? "unknown_first" : "unknown_level");
    }
    private void damage(List<String> parts,String text,int level,MobType type,float base) {
        float bonus=enchantment.getDamageBonus(level,type);
        if(bonus>base) parts.add(Texts.ui(text,Texts.number(bonus)));
    }
    boolean hasLevelTexts() { return Texts.find(key+".1")!=null || !Texts.ui("unknown_first").equals(level(1)); }

    /** 0 is best, -1 means it does not match. Every word has to appear somewhere, in English or Italian. */
    int match(String[] words) {
        if(nameEn==null) {
            String id=enchantment.getDescriptionId();
            nameEn=Texts.plain(Objects.requireNonNullElse(Texts.raw(id,false),name()));
            nameIt=Texts.plain(Objects.requireNonNullElse(Texts.raw(id,true),""));
            var s=new StringBuilder(this.id.toString()).append(' ').append(mod);
            for(boolean italian:new boolean[]{false,true}) {
                var keys=new ArrayList<>(List.of(key,id+".desc",id+".description"));
                for(int i=1;i<=max;i++) keys.add(key+"."+i);
                for(String type:types) keys.add("enchantguide.ui.type."+type);
                for(String k:keys) { String t=Texts.raw(k,italian); if(t!=null) s.append('\n').append(t); }
            }
            rest=Texts.plain(s.toString());
        }
        int worst=0;
        for(String w:words) {
            int score=nameEn.startsWith(w) || nameIt.startsWith(w) ? 0 : nameEn.contains(w) || nameIt.contains(w) ? 1 : rest.contains(w) ? 2 : -1;
            if(score<0) return -1;
            worst=Math.max(worst,score);
        }
        return worst;
    }
    /** Anvil price per level when it comes from an item. */
    int price() {
        return switch(enchantment.getRarity()) { case COMMON -> 1; case UNCOMMON -> 2; case RARE -> 4; case VERY_RARE -> 8; };
    }
}
