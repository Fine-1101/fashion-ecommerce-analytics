package org.example.fashion.image;

import java.util.*;
import java.util.function.Predicate;
import org.example.fashion.image.ImageModels.*;

/** Pure selection rules. Recognition and filesystem operations are performed by ImageService. */
public final class ImageSelector {
    public record Candidate(Long id, String path, Features features) {
        String hash() { return features.sha256(); }
    }
    public record Choice(String logicalName, Candidate image, String state, String reason) {}

    public List<Choice> select(List<Candidate> source, Options options) {
        List<Candidate> sorted=source.stream().sorted(Comparator.comparing(Candidate::path,String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Candidate::path)).toList();
        Map<String,Candidate> existing=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Candidate c : sorted) if (ImageFiles.NAMED.matcher(ImageFiles.fileName(c.path())).matches())
            existing.putIfAbsent(ImageFiles.stem(c.path()),c);
        Map<String,Candidate> unique=new LinkedHashMap<>();
        for (Candidate c : sorted) if ("SUCCESS".equals(c.features().recognitionState())
                && !ImageFiles.NAMED.matcher(ImageFiles.fileName(c.path())).matches()) unique.putIfAbsent(c.hash(),c);
        List<Candidate> candidates=List.copyOf(unique.values());
        List<Choice> result=new ArrayList<>();
        Set<String> main=new HashSet<>();
        for (int i=1;i<=5;i++) if (existing.containsKey("yz("+i+")")) main.add(existing.get("yz("+i+")").hash());

        // Dynamic programming maximizes filled slots, then matches FRONT / SIDE / BACK / FULL.
        record Plan(int score, List<Candidate> slots) {}
        Map<Integer,Plan> plans=new HashMap<>();
        int fixed=0;
        for (int i=0;i<4;i++) if (existing.containsKey("yz("+(i+1)+")")) fixed|=1<<i;
        plans.put(fixed,new Plan(0,new ArrayList<>(Collections.nCopies(4,null))));
        for (Candidate image : candidates) {
            if (!image.features().hasPerson() || main.contains(image.hash())) continue;
            Map<Integer,Plan> next=new HashMap<>(plans);
            for (var entry : plans.entrySet()) for (int slot=0;slot<4;slot++) {
                if ((entry.getKey() & (1<<slot))!=0) continue;
                int mask=entry.getKey()|(1<<slot);
                int score=entry.getValue().score()+10000+mainScore(image,slot);
                if (!next.containsKey(mask) || score>next.get(mask).score()) {
                    var slots=new ArrayList<>(entry.getValue().slots());
                    slots.set(slot,image);
                    next.put(mask,new Plan(score,slots));
                }
            }
            plans=next;
        }
        Plan best=plans.values().stream().max(Comparator.comparingInt(Plan::score)).orElseThrow();
        for (int i=0;i<4;i++) {
            Candidate chosen=best.slots().get(i);
            Choice choice=choice("yz("+(i+1)+")",chosen,existing,
                    chosen==null ? "缺少不同的模特照片" : mainScore(chosen,i)>=100 ? "匹配优先方向或景别" : "缺少优先类型，使用其他不同模特照片替代");
            result.add(choice);
            if (choice.image()!=null) main.add(choice.image().hash());
        }
        Candidate flat=pick(candidates,c -> flat(c),Set.of(),c -> "FRONT".equals(c.features().direction()) ? 10 : 0);
        var flatChoice=choice("yz(5)",flat,existing,flat==null ? "缺少服装平铺图" : "服装平铺图");
        result.add(flatChoice);
        if (flatChoice.image()!=null) main.add(flatChoice.image().hash());

        Clarification color=options.latest("COLOR_MEANING");
        Candidate colorImage=color==null ? null : pick(candidates,c -> c.features().hasPerson(),main,
                c -> (color.directions().contains(c.features().direction()) ? 100 : 0)
                        +(color.shotTypes().contains(c.features().shotType()) ? 100 : 0));
        result.add(choice("yc",colorImage,existing,color==null ? "待澄清颜色图原话“下面”的含义，请记录解释及确认人"
                : colorImage==null ? "排除全部主图后，缺少有人物主体的颜色图" : "排除主图，按已确认的方向和景别优先选择"));

        List<Candidate> existingPosters=sorted.stream().filter(c -> ImageFiles.POSTER.matcher(ImageFiles.fileName(c.path())).matches()).toList();
        Set<String> poster=new HashSet<>();
        for (Candidate c : existingPosters) poster.add(c.hash());
        String[] shots={"UPPER","FULL","LOWER"};
        for (int i=0;i<3;i++) {
            String name="ya("+(i+1)+")";
            if (!existingPosters.isEmpty()) {
                result.add(new Choice(name,existing.get(name),"SKIPPED","目录或子目录已有海报，整组跳过。触发文件 "+existingPosters.getFirst().path()));
            } else {
                final String shot=shots[i];
                Candidate image=pick(candidates,c -> c.features().hasPerson() && shot.equals(c.features().shotType()),poster,c -> 0);
                if (image!=null) poster.add(image.hash());
                result.add(choice(name,image,existing,image==null ? "缺少海报所需景别 "+shot : "海报按上半身、全身、下半身顺序选择"));
            }
        }

        Set<String> display=new HashSet<>(poster);
        existing.forEach((name,image) -> { if(name.toLowerCase(Locale.ROOT).startsWith("yo(")) display.add(image.hash()); });
        int available=(int)candidates.stream().filter(c -> c.features().hasPerson() && !poster.contains(c.hash())).count();
        int namedDisplays=(int)existing.keySet().stream().filter(k -> k.toLowerCase(Locale.ROOT).startsWith("yo(")).count();
        int displayCount=Math.min(5,Math.max(3,available+namedDisplays));
        for (int i=1;i<=displayCount;i++) {
            String name="yo("+i+")";
            Candidate image=pick(candidates,c -> c.features().hasPerson(),display,c -> 0);
            Choice selected=choice(name,image,existing,image==null ? "排除海报后，模特展示不足至少三张" : "模特展示排除海报，允许复用主图");
            if (selected.image()!=null) display.add(selected.image().hash());
            result.add(selected);
        }
        Candidate fabric=pick(candidates,c -> c.features().isFabricDetail(),Set.of(),c -> 0);
        result.add(choice("yk",fabric,existing,fabric==null ? "缺少展示面料特征的图片" : "展示可见面料特征"));

        Set<String> indices=new HashSet<>();
        for (int i=1;i<=2;i++) if(existing.containsKey("yb("+i+")")) indices.add(existing.get("yb("+i+")").hash());
        for (int i=1;i<=2;i++) {
            final String preferred=i==1 ? "FRONT" : "BACK";
            Candidate image=pick(candidates,ImageSelector::flat,indices,c -> preferred.equals(c.features().direction()) ? 10 : 0);
            Choice selected=choice("yb("+i+")",image,existing,image==null ? "缺少完整服装平铺图，局部细节不作为替代" : "优先完整服装正背平铺，排除局部细节");
            if(selected.image()!=null) indices.add(selected.image().hash());
            result.add(selected);
        }
        Set<String> accessories=new HashSet<>();
        for (int i=1;i<=3;i++) if(existing.containsKey("o("+i+")")) accessories.add(existing.get("o("+i+")").hash());
        for (int i=1;i<=3;i++) {
            Candidate image=pick(candidates,c -> !ImageAccessories.visible(c.features().accessories()).isEmpty(),accessories,
                    c -> ImageAccessories.preference(c.features().accessories()));
            Choice selected=choice("o("+i+")",image,existing,image==null ? "缺少不同的服饰配件照片，未确认的标签请依据原图复核"
                    : "可见服饰配件 "+String.join("、",ImageAccessories.visible(image.features().accessories())));
            if(selected.image()!=null) accessories.add(selected.image().hash());
            result.add(selected);
        }
        return List.copyOf(result);
    }

    private static boolean flat(Candidate c) {
        return c.features().isFlatLay() && !c.features().hasPerson()
                && !c.features().isFabricDetail() && !"DETAIL".equals(c.features().shotType());
    }
    private static int mainScore(Candidate c,int slot) {
        if (slot==3) return "FULL".equals(c.features().shotType()) ? 100 : 0;
        return List.of("FRONT","SIDE","BACK").get(slot).equals(c.features().direction()) ? 100 : 0;
    }
    private static Candidate pick(List<Candidate> pool,Predicate<Candidate> filter,Set<String> excluded,
            java.util.function.ToIntFunction<Candidate> score) {
        Candidate best=null;
        for (Candidate c : pool) if (!excluded.contains(c.hash()) && filter.test(c)
                && (best==null || score.applyAsInt(c)>score.applyAsInt(best))) best=c;
        return best;
    }
    private static Choice choice(String name,Candidate image,Map<String,Candidate> existing,String reason) {
        if(existing.containsKey(name)) return new Choice(name,existing.get(name),"SKIPPED","输入目录已有目标命名图片，保留原文件 "+existing.get(name).path());
        return new Choice(name,image,image==null ? "MISSING" : "PREVIEW",reason);
    }
}
