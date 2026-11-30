package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static ru.arena.guildmarket.economy.MarketUiModel.*;

class MarketUiModelTest {
    private List<MarketView.Row> rows(){return List.of(
        new MarketView.Row("minecraft:beetroot","Свёкла","farm",130,2600,91,10,10000,0,0,0,List.of(100L,130L)),
        new MarketView.Row("minecraft:diamond","Алмаз","mine",16000,320000,11200,2,10000,1,0,0,List.of(18000L,16000L)),
        new MarketView.Row("minecraft:coal","Уголь","mine",300,6000,210,20,10000,0,4,0,List.of(200L,300L)),
        new MarketView.Row("minecraft:stone","Камень","build",65,1300,45,20,10000,0,0,2,List.of(65L))
    );}
    @Test void searchIsCaseInsensitiveAndYoInsensitive(){assertEquals("Свёкла",filter(rows(),"  СВЕКЛА ",Filter.ALL,Sort.CATALOG).getFirst().name());}
    @Test void searchMatchesRegistryId(){assertEquals("Алмаз",filter(rows(),"diamond",Filter.ALL,Sort.CATALOG).getFirst().name());}
    @Test void sectorAndSearchAreCombined(){assertEquals(2,filter(rows(),"",Filter.MINE,Sort.CATALOG).size());assertTrue(filter(rows(),"Алмаз",Filter.FARM,Sort.CATALOG).isEmpty());}
    @Test void ownedIncludesInventoryMailAndEscrow(){assertEquals(3,filter(rows(),"",Filter.OWNED,Sort.CATALOG).size());}
    @Test void sortUsesPriceOrPercentageNotAbsoluteGain(){assertEquals("Алмаз",filter(rows(),"",Filter.ALL,Sort.PRICE).getFirst().name());assertEquals("Уголь",filter(rows(),"",Filter.ALL,Sort.CHANGE).getFirst().name());}
    @Test void emptySearchAndSortingDoNotMutateSource(){var input=rows();var result=filter(input,"",Filter.ALL,Sort.NAME);assertEquals("Свёкла",input.getFirst().name());assertEquals("Алмаз",result.getFirst().name());assertThrows(UnsupportedOperationException.class,()->result.clear());}
    @Test void emptyResultsStillHaveOnePage(){assertEquals(1,pages(0,2));assertEquals(1,pages(2,2));assertEquals(2,pages(3,2));}
    @Test void layoutKeepsFieldsAndRowsInsideAtSupportedSizes(){
        for(int[] size:List.of(new int[]{320,240},new int[]{427,240},new int[]{640,360},new int[]{960,540},new int[]{1920,1080})){
            var l=Layout.of(size[0],size[1]);assertTrue(l.x()>=0&&l.y()>=0);assertTrue(l.x()+l.w()<=size[0]);assertTrue(l.y()+l.h()<=size[1]);
            assertTrue(l.rightW()>=160);assertTrue(l.rows()>=2);assertTrue(45+l.rows()*25<=l.bodyH()-19);
            assertTrue(l.rightX()+l.rightW()<l.x()+l.w());assertTrue(l.bodyY()+l.bodyH()<l.y()+l.h()-24);
        }
    }
    @Test void desktopWindowIsCompactInsteadOfFillingTheScreen(){var l=Layout.of(1920,1080);assertEquals(600,l.w());assertEquals(340,l.h());assertTrue(l.rows()<=7);}
    @Test void mailTableRowsDoNotOverlapCollectionFooter(){for(int[] size:List.of(new int[]{320,240},new int[]{640,360},new int[]{1920,1080})){var l=Layout.of(size[0],size[1]);int rows=Math.max(1,(l.bodyH()-51)/34);assertTrue(27+(rows-1)*34+32<=l.bodyH()-21);}}
}
