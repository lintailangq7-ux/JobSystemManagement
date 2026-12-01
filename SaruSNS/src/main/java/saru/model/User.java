package saru.model;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import saru.AccountType;

/** ユーザー */
public class User {
	private int id;
	private String user_mail;
	private String user_name;
	private String bio;
	private String iconPath;  // ✅ 追加
	private String backgroundPath;
	private AccountType type;
	private long createdAt;
	private int followingCount;
	private int followerCount;
	private int postCount;
	private boolean followedByViewer;


	public int getId() { return id; }
	public void setId(int id) { this.id = id; }

	public String getUser_Mail() { return user_mail; }
	public void setUser_Mail(String username) { this.user_mail = username; }

	public String getUser_Name() { return user_name; }
	public void setUser_Name(String displayName) { this.user_name = displayName; }

	public String getBio() { return bio; }
	public void setBio(String bio) { this.bio = bio; }

	// ✅ アイコンパス：getter/setter追加
	public String getIconPath() { return iconPath; }
	public void setIconPath(String iconPath) { this.iconPath = iconPath; }
	

	public String getBackgroundPath() { return backgroundPath; }
	public void setBackgroundPath(String backgroundPath) { this.backgroundPath = backgroundPath; }

	public AccountType getType() { return type; }
	public void setType(AccountType type) { this.type = type; }

	public long getCreatedAt() { return createdAt; }
	public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

	public int getFollowingCount() { return followingCount; }
	public void setFollowingCount(int followingCount) { this.followingCount = followingCount; }

	public int getFollowerCount() { return followerCount; }
	public void setFollowerCount(int followerCount) { this.followerCount = followerCount; }

	public int getPostCount() { return postCount; }
	public void setPostCount(int postCount) { this.postCount = postCount; }

	public boolean isFollowedByViewer() { return followedByViewer; }
	public void setFollowedByViewer(boolean followedByViewer) { this.followedByViewer = followedByViewer; }

	public String getCreatedDate() {
		return DateTimeFormatter.ofPattern("yyyy/M/d").format(Instant.ofEpochMilli(createdAt).atZone(ZoneId.systemDefault()));
	}

	public long getAvatarHue() { return Avatar.hue(user_name); }
	public String getInitial() { return Avatar.initial(user_mail, user_name); }
}
