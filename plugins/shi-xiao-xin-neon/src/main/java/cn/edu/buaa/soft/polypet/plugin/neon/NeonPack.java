package cn.edu.buaa.soft.polypet.plugin.neon;

import cn.edu.buaa.soft.polypet.api.service.character.*;
import javafx.geometry.Dimension2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.image.Image;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.time.Duration;
import java.util.*;

/**
 * 士小信的 Neon 画法：动作表与原版相同，画面实时绘制。
 * 帧动画只清理动作表实际引用的格子，供实时绘制出错时代替。
 */
record NeonPack(Dimension2D cellSize,double baseline,Map<String,Animation> clips) implements RealtimeCharacterPack {

    record Cell(int row,int col,Integer ms,Cell blink) {}
    record Action(Integer ms,boolean loop,List<Cell> frames) {}
    record Table(String name,String sheet,int cellWidth,int cellHeight,int baseline,Map<String,Action> actions) {}

    /** 读取随插件打包的士小信素材；缺少或损坏时抛出异常，不返回不完整的外观。 */
    static NeonPack load() throws IOException {
        try (var json=NeonPack.class.getResourceAsStream("/neon/pack.json");
             var png=NeonPack.class.getResourceAsStream("/neon/spritesheet.png")) {
            if (json==null || png==null) throw new IOException("缺少士小信素材");
            Table table=JsonMapper.builder().build().readValue(json,Table.class);
            Image source=new Image(png);
            if(source.isError()) throw new IOException("精灵图解码失败",source.getException());
            int w=table.cellWidth(), h=table.cellHeight();
            var cache=new HashMap<Rectangle2D,Image>();
            var actions=new LinkedHashMap<String,Animation>();
            for(var entry:table.actions().entrySet()) {
                var normal=new ArrayList<Frame>();
                var blink=new ArrayList<Frame>();
                for(Cell cell:entry.getValue().frames()) {
                    var time=Duration.ofMillis(cell.ms()!=null?cell.ms():Objects.requireNonNullElse(entry.getValue().ms(),150));
                    normal.add(frame(source,cache,cell,time,w,h));
                    if(cell.blink()!=null) blink.add(frame(source,cache,cell.blink(),time,w,h));
                }
                actions.put(entry.getKey(),new Animation(normal,blink,entry.getValue().loop()));
            }
            return new NeonPack(new Dimension2D(w,h),table.baseline(),Map.copyOf(actions));
        }
    }

    private static Frame frame(Image sheet,Map<Rectangle2D,Image> cache,Cell cell,Duration time,int w,int h) {
        var region=new Rectangle2D(cell.col()*w,cell.row()*h,w,h);
        var image=cache.computeIfAbsent(region,r->Outline.clean(sheet,(int)r.getMinX(),(int)r.getMinY(),w,h));
        return new Frame(image,new Rectangle2D(0,0,w,h),time);
    }

    // 工厂方法：不同窗口不共享部件、物理状态或视线。
    @Override public CharacterRenderer createRenderer() { return new NeonRenderer(clips); }
    @Override public String displayName(){ return "士小信 Neon"; }
    @Override public Set<String> actions(){ return clips.keySet(); }
    @Override public Optional<Animation> animation(String action){ return Optional.ofNullable(clips.get(action)); }
}
