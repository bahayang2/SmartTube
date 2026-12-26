package com.liskovsoft.bilibili;

import android.content.Context;

import com.liskovsoft.mediaserviceinterfaces.ChannelGroupService;
import com.liskovsoft.mediaserviceinterfaces.CommentsService;
import com.liskovsoft.mediaserviceinterfaces.ContentService;
import com.liskovsoft.mediaserviceinterfaces.LiveChatService;
import com.liskovsoft.mediaserviceinterfaces.MediaItemService;
import com.liskovsoft.mediaserviceinterfaces.NotificationsService;
import com.liskovsoft.mediaserviceinterfaces.RemoteControlService;
import com.liskovsoft.mediaserviceinterfaces.ServiceManager;
import com.liskovsoft.mediaserviceinterfaces.SignInService;

public final class BiliServiceManager implements ServiceManager {
    private static Context app;
    private final ContentService content = new BiliContentService();
    private final CommentsService comments = new BiliCommentsService();

    private static class Holder {
        static final BiliServiceManager INSTANCE = new BiliServiceManager();
    }

    public static void init(Context context) {
        app = context.getApplicationContext();
        BiliSignInService.init(app);
        BiliSignInService.instance().addOnAccountChange(account -> BiliHttp.clear());
    }

    public static Context context() { return app; }
    public static BiliServiceManager instance() { return Holder.INSTANCE; }
    @Override public SignInService getSignInService() { return BiliSignInService.instance(); }
    @Override public CommentsService getCommentsService() { return comments; }
    @Override public ContentService getContentService() { return content; }
    @Override public MediaItemService getMediaItemService() { return BiliMediaItemService.instance(); }
    @Override public void invalidateCache() { BiliHttp.clear(); }

    // The shared interface includes client rotation and session hooks. Bilibili resolves
    // each stream afresh; there is no alternate player client or persistent format cache.
    @Override public void invalidateFormatCache() { BiliHttp.clear(); }
    @Override public void switchNextClient() { invalidateFormatCache(); }
    @Override public void switchNextClientNow() { invalidateFormatCache(); }
    @Override public void switchNextSubsFormat() { invalidateFormatCache(); }
    @Override public void reloadPlayerResponse(String id, String token) { invalidateFormatCache(); }
    @Override public void warmUpCacheIfNeeded() {}
    @Override public void allowRestrictedVideos(boolean allow) {}

    @Override public RemoteControlService getRemoteControlService() { throw new UnsupportedOperationException(); }
    @Override public LiveChatService getLiveChatService() { throw new UnsupportedOperationException(); }
    @Override public ChannelGroupService getChannelGroupService() { throw new UnsupportedOperationException(); }
    @Override public NotificationsService getNotificationsService() { throw new UnsupportedOperationException(); }
}
