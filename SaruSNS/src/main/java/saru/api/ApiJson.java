package saru.api;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;

import saru.dao.PostDao;
import saru.model.Post;
import saru.model.User;

/** API の返事 (JSON) を作る小さな道具 */
public final class ApiJson {
	private ApiJson() {}

	/** 文字列を JSON の文字列にする (" や \ や改行をエスケープ) */
	public static String str(String s) {
		if (s == null) return "null";
		StringBuilder sb = new StringBuilder("\"");
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			switch (c) {
				case '"' -> sb.append("\\\"");
				case '\\' -> sb.append("\\\\");
				case '\n' -> sb.append("\\n");
				case '\r' -> sb.append("\\r");
				case '\t' -> sb.append("\\t");
				default -> {
					if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
					else sb.append(c);
				}
			}
		}
		return sb.append('"').toString();
	}

	public static void write(HttpServletResponse res, int status, String json) throws IOException {
		res.setStatus(status);
		res.setContentType("application/json; charset=UTF-8");
		res.getWriter().write(json);
	}
	
	public static void mediaUP(HttpServletResponse res, int status, String json) throws IOException {
		
		
		
	}
	public static void error(HttpServletResponse res, int status, String message) throws IOException {
		write(res, status, "{\"error\":" + str(message) + "}");
	}

	public static String user(User u) {
	    return "{\"id\":" + u.getId()
	            + ",\"username\":" + str(u.getUser_Mail())
	            + ",\"displayName\":" + str(u.getUser_Name())
	            + ",\"bio\":" + str(u.getBio())
	            + ",\"iconPath\":" + str(u.getIconPath())
	            + ",\"backgroundPath\":" + str(u.getBackgroundPath()) // ✅ 追加
	            + ",\"type\":" + str(u.getType().getKey())
	            + ",\"followingCount\":" + u.getFollowingCount()
	            + ",\"followerCount\":" + u.getFollowerCount()
	            + ",\"postCount\":" + u.getPostCount() + "}";
	}


	/** 一覧。見ている人のアカウントの種類で、制限されたメディアを伏せる */
	public static String posts(List<Post> posts, Integer viewerId, String viewerType) {
		return posts(posts, viewerId.intValue(), viewerType);
	}
	
	



	public static String posts(List<Post> posts, int viewerId, String viewerType) {
		// メディアは、全部の投稿の分を、1回の問い合わせで取る
		Map<Integer, List<PostDao.MediaRow>> media;
		try {
			media = PostDao.mediaOfPosts(posts.stream().map(Post::getId).toList());
		} catch (SQLException e) {
			System.err.println("メディアの取得に失敗: " + e.getMessage());
			media = Map.of();
		}
		StringBuilder sb = new StringBuilder("[");
		for (int i = 0; i < posts.size(); i++) {
			if (i > 0) sb.append(',');
			Post p = posts.get(i);
			sb.append(postJson(p, viewerId, viewerType,
			        mediaJson(media.getOrDefault(p.getId(), List.of()), viewerType, p.getUserId() == viewerId)));
		}
		return sb.append(']').toString();
	}

	public static String post(Post p, int viewerId, String viewerType) {
	    return postJson(p, viewerId, viewerType,
	            mediaList(p.getId(), viewerType, p.getUserId() == viewerId));
	}
	

	/** メディアの一覧をJSONにする。見ている人の種類で、制限されたものを伏せる */
	private static String mediaJson(List<PostDao.MediaRow> media, String viewerType, boolean mine) {
		StringBuilder sb = new StringBuilder("[");
		for (int i = 0; i < media.size(); i++) {
			PostDao.MediaRow m = media.get(i);
			boolean blocked = !mine && (("mizaru".equals(viewerType) && "image".equals(m.type()))
			        || ("kikazaru".equals(viewerType) && "audio".equals(m.type())));
			if (i > 0) sb.append(',');
			sb.append("{\"id\":").append(m.id())
					.append(",\"type\":\"").append(m.type()).append("\"")
					.append(",\"blocked\":").append(blocked).append('}');
		}
		return sb.append(']').toString();
	}

	/** 1件の投稿のメディア(今までの呼び出しが動くように残す) */
	private static String mediaList(int postId, String viewerType, boolean mine) {
	    try {
	        return mediaJson(PostDao.mediaOf(postId), viewerType, mine);
	    } catch (Exception e) {
	        System.err.println("メディアの取得に失敗: " + e.getMessage());
	        return "[]";
	    }
	}
	
	private static String postJson(Post p, int viewerId, String viewerType, String mediaArray) {
		boolean canSeeText = PostDao.canSeePostText(viewerId, p.getUserId(), viewerType);
		String contentJson = canSeeText ? str(p.getText()) : "null";
		String textHiddenJson = canSeeText ? "false" : "true";

		return "{\"id\":" + p.getId()
				+ ",\"userId\":" + p.getUserId()
				+ ",\"content\":" + contentJson
				+ ",\"text\":" + contentJson
				+ ",\"textHidden\":" + textHiddenJson
				+ ",\"createdAt\":" + p.getCreatedAt()
				+ ",\"authorName\":" + str(p.getAuthorUser_name())
				+ ",\"authorType\":" + str(p.getAuthorType() == null ? null : p.getAuthorType().getKey())
				+ ",\"authorIcon\":" + str(p.getAuthorIcon())
				+ ",\"likeCount\":" + p.getLikeCount()
				+ ",\"liked\":" + p.isLiked()
				+ ",\"replyCount\":" + p.getReplyCount()
				+ ",\"media\":" + mediaArray + "}";
	}

	/** 他人に見せてよいユーザー情報(メールアドレスは入れない) */
	public static String publicUser(User u) {
	    return "{\"id\":" + u.getId()
	            + ",\"displayName\":" + str(u.getUser_Name())
	            + ",\"bio\":" + str(u.getBio())
	            + ",\"iconPath\":" + str(u.getIconPath())
	            + ",\"backgroundPath\":" + str(u.getBackgroundPath())
	            + ",\"type\":" + str(u.getType().getKey())
	            + ",\"followingCount\":" + u.getFollowingCount()
	            + ",\"followerCount\":" + u.getFollowerCount()
	            + ",\"postCount\":" + u.getPostCount()
	            + ",\"followed\":" + u.isFollowedByViewer()
	            + "}";
	}


	
	

}

