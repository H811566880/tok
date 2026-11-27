package com.ss.android.ugc.aweme.feed.model;

/** Minimal host statistics fixture for the production reflection adapter contract. */
public final class AwemeStatistics {
    private final long diggCount, commentCount, collectCount, shareCount;
    public AwemeStatistics(long diggCount, long commentCount, long collectCount, long shareCount) {
        this.diggCount = diggCount; this.commentCount = commentCount;
        this.collectCount = collectCount; this.shareCount = shareCount;
    }
    public long getDiggCount() { return diggCount; }
    public long getCommentCount() { return commentCount; }
    public long getCollectCount() { return collectCount; }
    public long getShareCount() { return shareCount; }
}
