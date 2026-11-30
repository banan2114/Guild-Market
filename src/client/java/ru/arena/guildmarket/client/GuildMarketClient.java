package ru.arena.guildmarket.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import ru.arena.guildmarket.MarketStore;
import ru.arena.guildmarket.economy.MarketView;
import ru.arena.guildmarket.network.MarketPackets.*;
import java.util.UUID;

public final class GuildMarketClient implements ClientModInitializer {
    @Override public void onInitializeClient(){
        KeyBinding open=KeyBindingHelper.registerKeyBinding(new KeyBinding("key.guildmarket.open",InputUtil.Type.KEYSYM,GLFW.GLFW_KEY_B,"category.guildmarket"));
        ClientTickEvents.END_CLIENT_TICK.register(client->{
            while(open.wasPressed()){
                if(!(client.currentScreen instanceof MarketScreen)&&!(client.currentScreen instanceof MarketChildScreen)
                    &&!send(new Request("open","",0,0,0,0,UUID.randomUUID()))&&client.player!=null)
                    client.player.sendMessage(Text.literal("Нужен Guild Market 0.5.0 на сервере."),false);
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(Reply.ID,(payload,context)->context.client().execute(()->{
            MarketView view=MarketStore.GSON.fromJson(payload.json(),MarketView.class);
            if(context.client().currentScreen instanceof MarketScreen screen)screen.accept(view,payload.token());
            else if(context.client().currentScreen instanceof MarketChildScreen child)child.parent.accept(view,payload.token());
            else if(payload.open())context.client().setScreen(new MarketScreen(view));
        }));
    }
    public static boolean send(Request request){
        if(!ClientPlayNetworking.canSend(Request.ID))return false;
        ClientPlayNetworking.send(request);return true;
    }
}
