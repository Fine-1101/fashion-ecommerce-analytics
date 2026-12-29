package org.example.fashion.image;

import java.time.LocalDateTime;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.example.fashion.image.ImageModels.*;
import static org.example.fashion.image.ImageSelector.*;

class ImageSelectorTest {
    private final ImageSelector selector=new ImageSelector();
    private final Options confirmed=new Options("测试授权人",LocalDateTime.now(),List.of(new Clarification(
            "COLOR_MEANING","测试问题","测试专用确认，优先侧面","测试业务代表",LocalDateTime.now(),List.of("SIDE"),List.of())));
    private Candidate image(long id,String direction,String shot,boolean person,boolean flat,boolean fabric,String... accessory) {
        return new Candidate(id,"folder/"+id+".png",new Features("SUCCESS",null,"hash-"+id,"image/png",20,"1",person,direction,shot,flat,fabric,List.of(accessory),List.of()));
    }
    private Choice find(List<Choice> values,String name) { return values.stream().filter(c -> c.logicalName().equals(name)).findFirst().orElseThrow(); }
    private List<Candidate> sample() {
        return new ArrayList<>(List.of(image(1,"FRONT","UPPER",true,false,false),image(2,"SIDE","UPPER",true,false,false),
                image(3,"BACK","UPPER",true,false,false),image(4,"FRONT","FULL",true,false,false),
                image(5,"FRONT","OTHER",false,true,false),image(6,"SIDE","FULL",true,false,false),
                image(7,"FRONT","LOWER",true,false,false),image(8,"UNKNOWN","DETAIL",false,false,true),
                image(9,"BACK","OTHER",false,true,false),image(10,"FRONT","UPPER",true,false,false,"包"),
                image(11,"FRONT","UPPER",true,false,false,"帽子"),image(12,"FRONT","UPPER",true,false,false,"围巾")));
    }

    @Test void allSevenCategoriesAndExplicitReuseRules() {
        var result=selector.select(sample(),confirmed);
        assertEquals(20,result.size());
        assertTrue(result.stream().allMatch(c -> c.state().equals("PREVIEW")));
        Set<Long> main=new HashSet<>();
        for(int i=1;i<=4;i++) assertTrue(main.add(find(result,"yz("+i+")").image().id()));
        assertEquals("FRONT",find(result,"yz(1)").image().features().direction());
        assertEquals("SIDE",find(result,"yz(2)").image().features().direction());
        assertEquals("BACK",find(result,"yz(3)").image().features().direction());
        assertEquals("FULL",find(result,"yz(4)").image().features().shotType());
        assertTrue(find(result,"yz(5)").image().features().isFlatLay());
        assertFalse(main.contains(find(result,"yc").image().id()));
        Set<Long> posters=new HashSet<>();
        for(int i=1;i<=3;i++) posters.add(find(result,"ya("+i+")").image().id());
        for(var choice : result) if(choice.logicalName().startsWith("yo(")) assertFalse(posters.contains(choice.image().id()));
        assertTrue(result.stream().filter(c -> c.logicalName().startsWith("yo(")).anyMatch(c -> main.contains(c.image().id())));
    }

    @Test void colorExcludesMainAndReportsMissingWhenOnlyAlternativeRemoved() {
        var candidates=sample().subList(0,6);
        var first=selector.select(candidates,confirmed);
        Long alternative=find(first,"yc").image().id();
        assertNotNull(alternative);
        var second=selector.select(candidates.stream().filter(c -> !c.id().equals(alternative)).toList(),confirmed);
        assertEquals("MISSING",find(second,"yc").state());
        assertNull(find(second,"yc").image());
    }

    @Test void absentBackViewUsesAnotherDistinctPhoto() {
        var candidates=sample().stream().filter(c -> !c.features().direction().equals("BACK")).toList();
        var result=selector.select(candidates,confirmed);
        var replacement=find(result,"yz(3)");
        assertEquals("PREVIEW",replacement.state());
        assertTrue(replacement.reason().contains("替代"));
        assertEquals(4,result.stream().filter(c -> c.logicalName().matches("yz\\([1-4]\\)")).map(c -> c.image().hash()).distinct().count());
    }

    @Test void duplicateContentCannotFillDifferentMainSlots() {
        Candidate one=image(1,"FRONT","UPPER",true,false,false);
        Candidate duplicate=new Candidate(2L,"nested/copy.png",one.features());
        var result=selector.select(List.of(one,duplicate),confirmed);
        assertEquals(1,result.stream().filter(c -> c.logicalName().matches("yz\\([1-4]\\)") && c.image()!=null).count());
        assertEquals("MISSING",find(result,"yz(5)").state());
    }

    @Test void nestedExistingPosterSkipsWholeGroupAndExcludesItsDuplicateFromDisplay() {
        var candidates=sample();
        Candidate original=candidates.getFirst();
        candidates.add(new Candidate(100L,"nested/deeper/YA(1).PNG",original.features()));
        var result=selector.select(candidates,confirmed);
        for(int i=1;i<=3;i++) assertEquals("SKIPPED",find(result,"ya("+i+")").state());
        assertTrue(result.stream().filter(c -> c.logicalName().startsWith("yo(") && c.image()!=null)
                .noneMatch(c -> c.image().hash().equals(original.hash())));
    }

    @Test void unconfirmedColorMeaningStaysVisible() {
        var result=selector.select(sample(),new Options("测试",LocalDateTime.now(),List.of()));
        assertEquals("MISSING",find(result,"yc").state());
        assertTrue(find(result,"yc").reason().contains("待澄清"));
        assertEquals("PREVIEW",find(result,"yk").state());
    }

    @Test void onlyFabricProducesHonestGapsAndNoIndexDetailSubstitute() {
        var result=selector.select(List.of(image(1,"UNKNOWN","DETAIL",false,true,true)),confirmed);
        assertEquals("PREVIEW",find(result,"yk").state());
        assertEquals("MISSING",find(result,"yb(1)").state());
        assertEquals("MISSING",find(result,"yb(2)").state());
        assertEquals("MISSING",find(result,"yz(1)").state());
        assertEquals(3,result.stream().filter(c -> c.logicalName().startsWith("yo(")).count());
    }

    @Test void existingNamedMainIsPreservedAndExcludedFromColor() {
        var person=image(1,"FRONT","UPPER",true,false,false);
        var result=selector.select(List.of(new Candidate(2L,"yz(1).png",person.features()),person),confirmed);
        assertEquals("SKIPPED",find(result,"yz(1)").state());
        assertEquals("MISSING",find(result,"yc").state());
    }

    @Test void repeatedSelectionIsDeterministic() {
        var first=selector.select(sample(),confirmed);
        var shuffled=sample();
        Collections.shuffle(shuffled,new Random(42));
        assertEquals(first,selector.select(shuffled,confirmed));
    }

    @Test void nonFashionObjectsAndNegatedLabelsNeverSatisfyAccessories() {
        var result=selector.select(List.of(image(1,"FRONT","UPPER",true,false,false,"bicycle"),
                image(2,"FRONT","UPPER",true,false,false,"nail polish","tattoo on forearm"),
                image(3,"FRONT","UPPER",true,false,false,"no hat","without bag")),confirmed);
        assertEquals(3,result.stream().filter(c -> c.logicalName().startsWith("o(") && c.state().equals("MISSING")).count());
    }

    @Test void bagsHatsAndScarvesArePreferredAndReasonsListOnlyFashionLabels() {
        var result=selector.select(List.of(image(1,"FRONT","UPPER",true,false,false,"sunglasses"),
                image(2,"FRONT","UPPER",true,false,false,"embellished handbag","bicycle"),
                image(3,"FRONT","UPPER",true,false,false,"brown fedora hat","tattoo on forearm"),
                image(4,"FRONT","UPPER",true,false,false,"红色围巾","nail polish")),confirmed);
        var chosen=result.stream().filter(c -> c.logicalName().startsWith("o(")).toList();
        assertEquals(Set.of(2L,3L,4L),new HashSet<>(chosen.stream().map(c -> c.image().id()).toList()));
        assertTrue(chosen.stream().noneMatch(c -> c.reason().contains("bicycle") || c.reason().contains("tattoo") || c.reason().contains("nail polish")));
    }

    @Test void unfamiliarAccessoriesRequireVisibleFeatureReviewAndGarmentHardwareIsExcluded() {
        assertFalse(ImageAccessories.fashion("unknown object"));
        assertFalse(ImageAccessories.fashion("white harness-style garment with metal rings"));
        assertFalse(ImageAccessories.fashion("没有包"));
        assertTrue(ImageAccessories.fashion("包包"));
        assertTrue(ImageAccessories.fashion("围巾"));
        assertTrue(ImageAccessories.fashion("brown fedora hat"));
        assertTrue(ImageAccessories.fashion("wristwatch"));
    }
}
