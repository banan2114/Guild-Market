package ru.arena.guildmarket.client;

import net.minecraft.client.gui.DrawContext;
import ru.arena.guildmarket.economy.MarketUiModel.*;
import static ru.arena.guildmarket.client.MarketWidgets.*;

final class CatalogueSettingsScreen extends MarketChildScreen {
    private Filter filter;private Sort sort;
    CatalogueSettingsScreen(MarketScreen parent){super(parent,"Настройки списка");filter=parent.catalogueFilter();sort=parent.catalogueSort();}
    @Override protected void init(){bounds(300,190);clearChildren();
        button(x+12,y+40,w-24,"Категория: "+new String[]{"все","земледелие","шахты","строительство","экспедиции","свои запасы","избранное"}[filter.ordinal()],false,()->{filter=Filter.values()[(filter.ordinal()+1)%Filter.values().length];init();});
        button(x+12,y+70,w-24,"Порядок: "+new String[]{"каталог","имя","дорогие сначала","рост цены"}[sort.ordinal()],false,()->{sort=Sort.values()[(sort.ordinal()+1)%4];init();});
        button(x+12,y+100,w-24,"Сбросить фильтры",false,()->{filter=Filter.ALL;sort=Sort.CATALOG;init();});
        button(x+12,y+h-30,w-24,"Готово",true,this::close);
    }
    @Override public void close(){parent.applyCatalogue(filter,sort);super.close();}
    @Override public void render(DrawContext c,int mx,int my,float delta){panel(c);super.render(c,mx,my,delta);}
}
