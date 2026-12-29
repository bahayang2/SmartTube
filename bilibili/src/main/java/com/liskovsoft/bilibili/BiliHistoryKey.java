package com.liskovsoft.bilibili;

public final class BiliHistoryKey {
    public final String id;
    public final String alias;
    private final String first;

    public BiliHistoryKey(String id, String alias) {
        this.id = id;
        this.alias = alias != null && !alias.isEmpty() && BiliItem.isArchive(id) && BiliItem.isArchive(alias)
                && (id.startsWith(alias + ":") || alias.startsWith(id + ":")) ? alias : null;
        first = this.alias == null ? null : id.indexOf(':') < 0 ? alias : id;
    }

    private BiliHistoryKey(String id, String bare, String first) {
        this.id = id;
        this.first = first;
        alias = id.equals(bare) ? first : id.equals(first) ? bare : null;
    }

    public static BiliHistoryKey forCard(String id) {
        if (!BiliItem.isArchive(id)) return new BiliHistoryKey(id, null);
        String bare = BiliVideoDetails.bvid(id);
        return new BiliHistoryKey(id, bare, BiliVideoDetails.cachedFirstPart(bare));
    }

    public BiliHistoryKey updatedFor(BiliHistoryKey current) {
        if (alias == null) return this;
        if (current.first != null && !first.equals(current.first) &&
                first.regionMatches(0, current.first, 0, first.indexOf(':') + 1)) {
            return new BiliHistoryKey(first, null);
        }
        if (current.first == null && alias.equals(current.id)) return new BiliHistoryKey(first, null);
        return this;
    }

    public boolean matches(BiliHistoryKey saved) {
        String key = saved.updatedFor(this).id;
        return id.equals(key) || alias != null && alias.equals(key);
    }

    public boolean matchesCard(BiliHistoryKey saved) {
        return matches(saved) || first == null && id.equals(saved.alias);
    }

    public boolean matchesRemoval(BiliHistoryKey saved) {
        return id.equals(saved.id) || id.equals(saved.alias) && (first == null || first.equals(saved.first));
    }

    public BiliHistoryKey afterMark(BiliHistoryKey saved) {
        if (first != null || saved == null || saved.alias == null) return this;
        return new BiliHistoryKey(id, id.equals(saved.id) ? saved.alias : saved.id);
    }
}
