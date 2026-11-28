package client.sin30.manager;

import client.sin30.account.AccountService;
import client.sin30.event.EventTarget;
import client.sin30.event.impl.ChatEvent;
import client.sin30.utils.misc.ChatUtil;

/** In-game account lookup backed by the injector session bridge. */
public final class AccountCommands {
    @EventTarget
    public void onChat(ChatEvent event) {
        String command = event.getMessage().trim();
        if (!(command.equalsIgnoreCase(".account") || command.equalsIgnoreCase(".acc")
                || command.equalsIgnoreCase(".whoami"))) return;
        event.setCancelled(true);
        ChatUtil.print("账号信息查询中…");
        AccountService.refreshAsync(snapshot -> ChatUtil.print(snapshot.summary()));
    }
}
