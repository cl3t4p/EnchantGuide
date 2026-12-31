package enchantguide.client;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.*;
import java.text.Normalizer;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;

/** The texts in English and in Italian at the same time, whatever language the game uses. */
final class Texts {
    private static final Path FILE=FMLPaths.CONFIGDIR.get().resolve("enchantguide-client.txt");
    private static Map<String,String> en,it;
    private static Boolean italian;

    static void clear() { en=null; it=null; }
    static boolean italian() {
        if(italian==null) {
            String saved="";
            try { if(Files.exists(FILE)) saved=Files.readString(FILE).trim(); } catch(IOException ignored) {}
            italian=saved.isEmpty() ? Minecraft.getInstance().getLanguageManager().getSelected().startsWith("it") : saved.equals("it");
        }
        return italian;
    }
    static void toggle() {
        italian=!italian();
        try { Files.writeString(FILE,italian ? "it" : "en"); }
        catch(IOException e) { LogUtils.getLogger().warn("Could not save the guide's language",e); }
    }
    private static void load() {
        if(en!=null) return;
        var spaces=new TreeSet<>(List.of("minecraft",enchantguide.EnchantGuide.ID));
        for(var id:ForgeRegistries.ENCHANTMENTS.getKeys()) spaces.add(id.getNamespace());
        it=read(spaces,"it_it");
        en=read(spaces,"en_us");
    }
    private static Map<String,String> read(Set<String> spaces,String language) {
        var map=new HashMap<String,String>();
        var manager=Minecraft.getInstance().getResourceManager();
        for(String space:spaces) for(var file:manager.getResourceStack(new ResourceLocation(space,"lang/"+language+".json"))) {
            try(var in=file.open()) {
                Language.loadFromJson(in,(key,value) -> { if(key.startsWith("enchant")) map.put(key,value); });
            } catch(IOException | RuntimeException e) {
                LogUtils.getLogger().warn("Skipped a broken language file: {} {}",space,language);
            }
        }
        return map;
    }
    /** Text in one language, or null. */
    static String raw(String key,boolean inItalian) { load(); return (inItalian ? it : en).get(key); }
    /** Text in the chosen language, else English, else the game's language, else null. */
    static String find(String key) {
        String s=raw(key,italian());
        if(s==null) s=raw(key,false);
        return s!=null ? s : I18n.exists(key) ? I18n.get(key) : null;
    }
    static String ui(String key,Object... values) {
        String s=find("enchantguide.ui."+key);
        if(s==null) return key;
        for(int i=0;i<values.length;i++) s=s.replace("{"+i+"}",String.valueOf(values[i]));
        return s;
    }
    static String number(double value) {
        String s=String.format(Locale.ROOT,"%.2f",value).replaceAll("0+$","").replaceAll("\\.$","");
        return italian() ? s.replace('.',',') : s;
    }
    /** Lower case without accents, so "rapidita" finds "Rapidità". */
    static String plain(String s) {
        return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}+","").replace('’','\'').toLowerCase(Locale.ROOT);
    }
    static String roman(int n) {
        if(n<1 || n>399) return String.valueOf(n);
        int[] v={100,90,50,40,10,9,5,4,1}; String[] r={"C","XC","L","XL","X","IX","V","IV","I"};
        var s=new StringBuilder();
        for(int i=0;i<v.length;i++) while(n>=v[i]) { s.append(r[i]); n-=v[i]; }
        return s.toString();
    }
}
