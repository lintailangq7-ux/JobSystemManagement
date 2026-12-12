package saru.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

import saru.AccountType;
import saru.model.Post;

public final class PostDao {
	private PostDao() {}

	private static final String SELECT = """
			SELECT p.id, p.user_id, p.body, p.created_at,
			       u.user_name AS author_user_name,
			       u.user_mail AS author_user_mail,
			       u.account_type AS author_type,
			       u.icon_path AS author_icon,			       
			       (SELECT COUNT(*) FROM likes WHERE post_id = p.id) AS like_count,
			       EXISTS(SELECT 1 FROM likes WHERE post_id = p.id AND user_id = ?) AS liked,
			       (SELECT COUNT(*) FROM comments WHERE post_id = p.id) AS reply_count
			FROM posts p
			JOIN users u ON u.id = p.user_id
			""";

	
	
	public record MediaRow(int id, String type, String fileName) {}

	/** 投稿に付いているメディア(古い順) */
	public static List<MediaRow> mediaOf(int postId) throws SQLException {
		String sql = "SELECT id, type, file_path FROM media WHERE post_id = ? ORDER BY id";
		try (Connection conn = Db.get(); PreparedStatement ps = conn.prepareStatement(sql)) {
			ps.setInt(1, postId);
			try (ResultSet rs = ps.executeQuery()) {
				List<MediaRow> list = new ArrayList<>();
				while (rs.next()) list.add(new MediaRow(rs.getInt("id"), rs.getString("type"), rs.getString("file_path")));
				return list;
			}
		}
	}
	
	/** 投稿に付いているメディア(古い順) */
	public static java.util.Map<Integer, List<MediaRow>> mediaOfPosts(List<Integer> postIds) throws SQLException {
		java.util.Map<Integer, List<MediaRow>> map = new java.util.HashMap<>();
		if (postIds.isEmpty()) return map;
		String marks = String.join(",", java.util.Collections.nCopies(postIds.size(), "?"));
		String sql = "SELECT id, post_id, type, file_path FROM media WHERE post_id IN (" + marks + ") ORDER BY id";
		try (Connection conn = Db.get(); PreparedStatement ps = conn.prepareStatement(sql)) {
			for (int i = 0; i < postIds.size(); i++) ps.setInt(i + 1, postIds.get(i));
			try (ResultSet rs = ps.executeQuery()) {
				while (rs.next()) {
					map.computeIfAbsent(rs.getInt("post_id"), k -> new ArrayList<>())
							.add(new MediaRow(rs.getInt("id"), rs.getString("type"), rs.getString("file_path")));
				}
			}
		}
		return map;
	}


	/** 見ている人が、見てよい投稿だけにする条件。? は2つ(どちらも見ている人の id) */
	static final String VISIBLE = """
			(p.visibility = 'public'
			 OR p.user_id = ?
			 OR (p.visibility = 'followers' AND EXISTS (
			       SELECT 1 FROM follows f WHERE f.follower_id = ? AND f.followee_id = p.user_id)))
			""";

	public static List<Post> timeline(int viewerId, boolean homeOnly, int before, int limit) throws SQLException {
		String scope = homeOnly
				? " AND p.user_id IN (SELECT followee_id FROM follows WHERE follower_id = ?)" // フォロー中だけ
				: " AND p.user_id <> ?"; // 自分の投稿は除く
		StringBuilder sql = new StringBuilder(SELECT + " WHERE " + VISIBLE + scope);
		List<Object> params = new ArrayList<>(List.of(viewerId, viewerId, viewerId, viewerId));
		if (before > 0) {
			sql.append(" AND p.id < ?");
			params.add(before);
		}
		sql.append(" ORDER BY p.id DESC LIMIT ?");
		params.add(limit);
		return query(sql.toString(), params.toArray());
	}

	/** 今までの呼び出しが動くように、残しておく */
	public static List<Post> timeline(int viewerId, boolean homeOnly) throws SQLException {
		return timeline(viewerId, homeOnly, 0, 100);
	}

	public static List<Post> byUser(int viewerId, int userId) throws SQLException {
		return query(SELECT + " WHERE p.user_id = ? AND " + VISIBLE
				+ " ORDER BY p.created_at DESC, p.id DESC", viewerId, userId, viewerId, viewerId);
	}

	public static Post findById(int viewerId, int id) throws SQLException {
		List<Post> list = query(SELECT + " WHERE p.id = ? AND " + VISIBLE, viewerId, id, viewerId, viewerId);
		return list.isEmpty() ? null : list.get(0);
	}
	
	public record NewMedia(String type, String fileName, Long dhash, String mfcc) {
		/** 特徴がないメディア(今までの呼び出しは、これで動く) */
		public NewMedia(String type, String fileName) {
			this(type, fileName, null, null);
		}
	}
	
	/** 投稿作成 */
	public static int create(int userId, String body, String visibility, List<NewMedia> media) throws SQLException {
	    try (Connection conn = Db.get()) {
	        conn.setAutoCommit(false);
	        try {
	            int postId;
	            // ✅ visibility をINSERT文から削除！引数はそのまま受け取るだけ
	            try (PreparedStatement ps = conn.prepareStatement(
	                    "INSERT INTO posts (user_id, body, visibility) VALUES (?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
	                ps.setInt(1, userId);
	                ps.setString(2, body.isEmpty() ? null : body);
	                ps.setString(3, visibility);
	                ps.executeUpdate();
	                try (ResultSet keys = ps.getGeneratedKeys()) {
	                    keys.next();
	                    postId = keys.getInt(1);
	                }
	            }
	            if (!media.isEmpty()) {
	            	try (PreparedStatement ins = conn.prepareStatement(
	            			"INSERT INTO media (post_id, type, file_path, dhash) VALUES (?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS);
	            			PreparedStatement feat = conn.prepareStatement(
	            					"INSERT INTO media_features (media_id, kind, vec) VALUES (?, 'mfcc', ?)")) {
	            		for (NewMedia m : media) {
	            			ins.setInt(1, postId);
	            			ins.setString(2, m.type());
	            			ins.setString(3, m.fileName());
	            			if (m.dhash() == null) ins.setNull(4, Types.BIGINT);
	            			else ins.setLong(4, m.dhash());
	            			ins.executeUpdate();
	            			if (m.mfcc() != null) {
	            				int mediaId;
	            				try (ResultSet keys = ins.getGeneratedKeys()) {
	            					keys.next();
	            					mediaId = keys.getInt(1);
	            				}
	            				feat.setInt(1, mediaId);
	            				feat.setString(2, m.mfcc());
	            				feat.executeUpdate();
	            				
	            				
	            				// ★ ここから自動タグ付け（画像の場合のみ）
	            			    if ("image".equals(m.type()) && m.dhash() != null) {
	            			        // 候補との距離を計算してタグを付ける処理は
	            			        // PostsApiServlet からキーワードリストを渡すか、
	            			        // ここに候補を持たせる必要があります。
	            			        // 今は一旦コメントアウトして、次のステップで完成させます。
	            			    }
	            			}
	            		}
	            	}
	            }
	            conn.commit();
	            return postId;
	        } catch (SQLException | RuntimeException e) {
	            conn.rollback();
	            throw e;
	        } finally {
	            conn.setAutoCommit(true);
	        }
	    }
	}
	
	public static void addAutoTag(int mediaId, String keyword) throws SQLException {
	    // 1. tagsテーブルにキーワードがなければ追加
	    String insertTag = "INSERT IGNORE INTO tags (name) VALUES (?)";
	    try (Connection conn = Db.get();
	         PreparedStatement ps = conn.prepareStatement(insertTag)) {
	        ps.setString(1, keyword);
	        ps.executeUpdate();
	    }

	    // 2. tag_id を取得
	    int tagId;
	    String selectTag = "SELECT id FROM tags WHERE name = ?";
	    try (Connection conn = Db.get();
	         PreparedStatement ps = conn.prepareStatement(selectTag)) {
	        ps.setString(1, keyword);
	        try (ResultSet rs = ps.executeQuery()) {
	            if (!rs.next()) {
	                throw new SQLException("タグの取得に失敗: " + keyword);
	            }
	            tagId = rs.getInt("id");
	        }
	    }

	    // 3. media_tags に登録（重複防止）
	    String insertMediaTag = """
	        INSERT IGNORE INTO media_tags (media_id, tag_id, source)
	        VALUES (?, ?, 'auto')
	        """;
	    try (Connection conn = Db.get();
	         PreparedStatement ps = conn.prepareStatement(insertMediaTag)) {
	        ps.setInt(1, mediaId);
	        ps.setInt(2, tagId);
	        ps.executeUpdate();
	    }
	}
	

	/** 見ている人が、画像の指紋が近い順に */
	public static List<Post> searchByDHash(int viewerId, long hash, int limit) throws SQLException {
		String sql = SELECT
				+ " JOIN (SELECT post_id, MIN(BIT_COUNT(dhash ^ ?)) AS dist FROM media"
				+ " WHERE type = 'image' AND dhash IS NOT NULL GROUP BY post_id) d ON d.post_id = p.id"
				+ " WHERE " + VISIBLE
				+ " ORDER BY d.dist ASC, p.id DESC LIMIT ?";
		return query(sql, viewerId, hash, viewerId, viewerId, limit);
	}

	public record FeatureRow(int postId, String vec) {}

	/** 見てよい投稿の音声の特徴を、全部読む */
	public static List<FeatureRow> audioFeatures(int viewerId) throws SQLException {
		String sql = "SELECT m.post_id, f.vec FROM media_features f"
				+ " JOIN media m ON m.id = f.media_id JOIN posts p ON p.id = m.post_id"
				+ " WHERE f.kind = 'mfcc' AND " + VISIBLE;
		List<FeatureRow> rows = new ArrayList<>();
		try (Connection conn = Db.get(); PreparedStatement ps = conn.prepareStatement(sql)) {
			ps.setInt(1, viewerId);
			ps.setInt(2, viewerId);
			try (ResultSet rs = ps.executeQuery()) {
				while (rs.next()) rows.add(new FeatureRow(rs.getInt("post_id"), rs.getString("vec")));
			}
		}
		return rows;
	}

	/** id の並びのとおりに、投稿を返す */
	public static List<Post> findInOrder(int viewerId, List<Integer> ids) throws SQLException {
		if (ids.isEmpty()) return new ArrayList<>();
		String marks = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
		List<Object> params = new ArrayList<>();
		params.add(viewerId);
		params.addAll(ids);
		params.add(viewerId);
		params.add(viewerId);
		List<Post> found = query(SELECT + " WHERE p.id IN (" + marks + ") AND " + VISIBLE, params.toArray());
		java.util.Map<Integer, Post> byId = new java.util.HashMap<>();
		for (Post p : found) byId.put(p.getId(), p);
		List<Post> ordered = new ArrayList<>();
		for (int id : ids) {
			Post p = byId.get(id);
			if (p != null) ordered.add(p);
		}
		return ordered;
	}

	/** アカウントの種類 (mizaru / iwazaru / kikazaru) */
	public static String accountType(int userId) throws SQLException {
		try (Connection conn = Db.get();
				PreparedStatement ps = conn.prepareStatement("SELECT account_type FROM users WHERE id = ?")) {
			ps.setInt(1, userId);
			try (ResultSet rs = ps.executeQuery()) {
				return rs.next() ? rs.getString(1) : null;
			}
		}
	}


	/** 投稿削除 */
	public static boolean delete(int postId, int userId) throws SQLException {
		try (Connection conn = Db.get();
				PreparedStatement ps = conn.prepareStatement("DELETE FROM posts WHERE id = ? AND user_id = ?")) {
			ps.setInt(1, postId);
			ps.setInt(2, userId);
			return ps.executeUpdate() > 0;
		}
	}
	
	public record MediaFile(String type, String fileName) {}

	/** 自分の投稿に付いているファイルの名前 (削除の前に、先に控える) */
	public static List<MediaFile> mediaFiles(int postId, int userId) throws SQLException {
		String sql = "SELECT m.type, m.file_path FROM media m JOIN posts p ON p.id = m.post_id"
				+ " WHERE p.id = ? AND p.user_id = ?";
		List<MediaFile> list = new ArrayList<>();
		try (Connection conn = Db.get(); PreparedStatement ps = conn.prepareStatement(sql)) {
			ps.setInt(1, postId);
			ps.setInt(2, userId);
			try (ResultSet rs = ps.executeQuery()) {
				while (rs.next()) list.add(new MediaFile(rs.getString("type"), rs.getString("file_path")));
			}
		}
		return list;
	}
	
	/** テキスト検索:本文・メディアのタイトル・タグ。見てよい投稿だけ */
	public static List<Post> searchByText(int viewerId, String viewerType, String keyword, int limit)
			throws SQLException {
		// LIKE の % と _ は、文字として探す(! で打ち消す)
		String like = "%" + keyword.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";

		List<Object> params = new ArrayList<>();
		params.add(viewerId); // SELECT の liked
		params.add(viewerId); // VISIBLE の1つ目
		params.add(viewerId); // VISIBLE の2つ目

		List<String> conds = new ArrayList<>();

		// 本文と文字のタグ:言わざるは、他人の本文が見えないので、自分の投稿だけが対象
		boolean textOk = !"iwazaru".equals(viewerType);
		String own = textOk ? "" : "p.user_id = ? AND ";
		conds.add("(" + own + "p.body LIKE ? ESCAPE '!')");
		if (!textOk) params.add(viewerId);
		params.add(like);

		conds.add("(" + own + "EXISTS (SELECT 1 FROM post_tags pt JOIN tags t ON t.id = pt.tag_id"
				+ " WHERE pt.post_id = p.id AND t.name LIKE ? ESCAPE '!'))");
		if (!textOk) params.add(viewerId);
		params.add(like);

		// メディアのタイトルとタグ:見ざるは画像、聞かざるは音声を、検索の対象から外す
		String types = "mizaru".equals(viewerType) ? "m.type = 'audio'"
				: "kikazaru".equals(viewerType) ? "m.type = 'image'" : "1 = 1";
		conds.add("EXISTS (SELECT 1 FROM media m WHERE m.post_id = p.id AND " + types
				+ " AND (m.title LIKE ? ESCAPE '!' OR EXISTS (SELECT 1 FROM media_tags mt"
				+ " JOIN tags t ON t.id = mt.tag_id WHERE mt.media_id = m.id AND t.name LIKE ? ESCAPE '!')))");
		params.add(like);
		params.add(like);

		String sql = SELECT + " WHERE " + VISIBLE + " AND (" + String.join(" OR ", conds) + ")"
				+ " ORDER BY p.created_at DESC, p.id DESC LIMIT ?";
		params.add(limit);
		return query(sql, params.toArray());
	}
	
	/** 投稿編集 */
	public static boolean update(int postId, int userId, String body, String visibility,
	        List<Integer> removeIds, List<NewMedia> media) throws SQLException {
	    try (Connection conn = Db.get()) {
	        conn.setAutoCommit(false);
	        try {
	            try (PreparedStatement ps = conn.prepareStatement(
	                    "UPDATE posts SET body = ?, visibility = COALESCE(?, visibility) WHERE id = ? AND user_id = ?")) {
	                ps.setString(1, body.isEmpty() ? null : body);
	                ps.setString(2, visibility);
	                ps.setInt(3, postId);
	                ps.setInt(4, userId);
	                if (ps.executeUpdate() == 0) {
	                    conn.rollback();
	                    return false;
	                }
	            }
	            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM media WHERE id = ? AND post_id = ?")) {
	                for (int id : removeIds) {
	                    ps.setInt(1, id);
	                    ps.setInt(2, postId);
	                    ps.executeUpdate();
	                }
	            }
	            insertMedia(conn, postId, media);
	            conn.commit();
	            return true;
	        } catch (SQLException | RuntimeException e) {
	            conn.rollback();
	            throw e;
	        } finally {
	            conn.setAutoCommit(true);
	        }
	    }
	}

	private static void insertMedia(Connection conn, int postId, List<NewMedia> media) throws SQLException {
	    try (PreparedStatement ins = conn.prepareStatement(
	            "INSERT INTO media (post_id, type, file_path, dhash) VALUES (?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS);
	         PreparedStatement feat = conn.prepareStatement(
	            "INSERT INTO media_features (media_id, kind, vec) VALUES (?, 'mfcc', ?)")) {
	        for (NewMedia m : media) {
	            ins.setInt(1, postId);
	            ins.setString(2, m.type());
	            ins.setString(3, m.fileName());
	            if (m.dhash() == null) ins.setNull(4, Types.BIGINT);
	            else ins.setLong(4, m.dhash());
	            ins.executeUpdate();
	            if (m.mfcc() != null) {
	                try (ResultSet keys = ins.getGeneratedKeys()) {
	                    keys.next();
	                    feat.setInt(1, keys.getInt(1));
	                }
	                feat.setString(2, m.mfcc());
	                feat.executeUpdate();
	            }
	        }
	    }
	}

	
	public static boolean isOwnMedia(int userId, int mediaId) throws SQLException {
	    String sql = "SELECT 1 FROM media m JOIN posts p ON p.id = m.post_id WHERE m.id = ? AND p.user_id = ?";
	    try (Connection conn = Db.get(); PreparedStatement ps = conn.prepareStatement(sql)) {
	        ps.setInt(1, mediaId);
	        ps.setInt(2, userId);
	        try (ResultSet rs = ps.executeQuery()) {
	            return rs.next();
	        }
	    }
	}
	
	 static List<Post> query(String sql, Object... params) throws SQLException {
		try (Connection conn = Db.get(); PreparedStatement ps = conn.prepareStatement(sql)) {
			for (int i = 0; i < params.length; i++) {
				ps.setObject(i + 1, params[i]);
			}
			try (ResultSet rs = ps.executeQuery()) {
				List<Post> list = new ArrayList<>();
				while (rs.next()) list.add(map(rs));
				return list;
			}
		}
	}
	
	/** 見てよい投稿のメディアを1件(存在しない、または見てはいけない投稿なら null) */
	public static MediaRow findVisibleMedia(int viewerId, int mediaId) throws SQLException {
		String sql = "SELECT m.id, m.type, m.file_path FROM media m JOIN posts p ON p.id = m.post_id"
				+ " WHERE m.id = ? AND " + VISIBLE;
		try (Connection conn = Db.get(); PreparedStatement ps = conn.prepareStatement(sql)) {
			ps.setInt(1, mediaId);
			ps.setInt(2, viewerId);
			ps.setInt(3, viewerId);
			try (ResultSet rs = ps.executeQuery()) {
				return rs.next() ? new MediaRow(rs.getInt("id"), rs.getString("type"), rs.getString("file_path")) : null;
			}
		}
	}
	
	/** 投稿の本文を見てよいか判定 */
	public static boolean canSeePostText(int viewerId, int postAuthorId, String viewerType) {
	    if (viewerId == postAuthorId) return true;
	    return !"iwazaru".equals(viewerType);
	}


	private static Post map(ResultSet rs) throws SQLException {
	    Post p = new Post();
	    p.setId(rs.getInt("id"));
	    p.setUserId(rs.getInt("user_id"));
	    p.setText(rs.getString("body") == null ? "" : rs.getString("body")); // ✅ null→空文字
	    p.setCreatedAt(rs.getTimestamp("created_at").getTime());
	    p.setAuthorUser_name(rs.getString("author_user_name") == null ? "" : rs.getString("author_user_name"));
	    p.setAuthorUser_mail(rs.getString("author_user_mail") == null ? "" : rs.getString("author_user_mail"));
	    p.setAuthorType(AccountType.of(rs.getString("author_type")));
	    p.setAuthorIcon(rs.getString("author_icon"));
	    p.setLikeCount(rs.getInt("like_count"));
	    p.setLiked(rs.getBoolean("liked"));
	    p.setReplyCount(rs.getInt("reply_count"));
	    return p;
	}
}