package com.j4tm.stw.client;

import com.j4tm.stw.EditorPayload;
import com.j4tm.stw.WheelPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public class STWClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(WheelPayload.TYPE, (payload, context) ->
                context.client().setScreenAndShow(
                        new WheelScreen(payload.rewards(), payload.winner())));
        ClientPlayNetworking.registerGlobalReceiver(EditorPayload.TYPE, (payload, context) ->
                context.client().setScreenAndShow(new EditorScreen(payload)));
    }
}