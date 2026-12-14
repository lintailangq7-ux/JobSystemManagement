package saru.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import saru.model.Comment;
import saru.model.CommentMedia;

public final class CommentDAO {

	private static final String SELECT = """
			SELECT c.id, c.post_id, c.user_id, c.body, c.created_at,
			       u.user_name AS author_user_name,
			       u.user_mail AS author_user_mail,
			       u.account_type AS author_type,
			       (SELECT COUNT(*) FROM comment_likes WHERE comment_id = c.id) AS like_count,
			       EXISTS(SELECT 1 FROM comment_likes WHERE comment_id = c.id AND user_id = ?) AS liked
			FROM comments c
			JOIN users u ON u.id = c.user_id
			""";

	/** 投稿のコメント一覧(新しい順)。viewerId は「いいね済みか」の判定に使う */
	public static List<Comment> findCommentList(int viewerId, int postId) throws SQLException {
		String sql = SELECT + " WHERE c.post_id = ? ORDER BY c.created_at DESC, c.id DESC";

		try (Connection conn = Db.get()) {
			List<Comment> list = new ArrayList<>();
			try (PreparedStatement ps = conn.prepareStatement(sql)) {
				ps.setInt(1, viewerId);
				ps.setInt(2, postId);
				try (ResultSet rs = ps.executeQuery()) {
					while (rs.next()) list.add(map(rs));
				}
			}
			Map<Integer, List<CommentMedia>> media = findMediaByPost(conn, postId);
			for (Comment c : list) {
				c.setMedia(media.getOrDefault(c.getId(), new ArrayList<>()));
			}
			return list;
		}
	}

	/** 投稿についたコメントの画像・音声を、まとめて1回で読む */
	private static Map<Integer, List<CommentMedia>> findMediaByPost(Connection conn, int postId)
			throws SQLException {
		String sql = """
				SELECT m.id, m.comment_id, m.type, m.file_path
				FROM comment_media m
				JOIN comments c ON c.id = m.comment_id
				WHERE c.post_id = ?
				ORDER BY m.id
				""";
		Map<Integer, List<CommentMedia>> map = new HashMap<>();
		try (PreparedStatement ps = conn.prepareStatement(sql)) {
			ps.setInt(1, postId);
			try (ResultSet rs = ps.executeQuery()) {
				while (rs.next()) {
					map.computeIfAbsent(rs.getInt("comment_id"), k -> new ArrayList<>())
							.add(new CommentMedia(rs.getInt("id"), rs.getString("type"),
									rs.getString("file_path")));
				}
			}
		}
		return map;
	}

	/** 本文だけのコメント作成(今までの呼び出し方のまま使える) */
	public static boolean create(int postId, int userId, String body) throws SQLException {
		return create(postId, userId, body, List.of()) > 0;
	}

	/** 画像・音声つきのコメント作成。作ったコメントの id を返す */
	public static int create(int postId, int userId, String body, List<CommentMedia> media)
			throws SQLException {
		String sql = "INSERT INTO comments (post_id, user_id, body) VALUES (?, ?, ?)";
		String mediaSql = "INSERT INTO comment_media (comment_id, type, file_path) VALUES (?, ?, ?)";

		try (Connection conn = Db.get()) {
			conn.setAutoCommit(false);
			try {
				int commentId;
				try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
					ps.setInt(1, postId);
					ps.setInt(2, userId);
					ps.setString(3, body == null ? "" : body);
					ps.executeUpdate();
					try (ResultSet keys = ps.getGeneratedKeys()) {
						keys.next();
						commentId = keys.getInt(1);
					}
				}
				try (PreparedStatement ps = conn.prepareStatement(mediaSql)) {
					for (CommentMedia m : media) {
						ps.setInt(1, commentId);
						ps.setString(2, m.getType());
						ps.setString(3, m.getFilePath());
						ps.executeUpdate();
					}
				}
				conn.commit();
				return commentId;
			} catch (SQLException | RuntimeException e) {
				conn.rollback();
				throw e;
			} finally {
				conn.setAutoCommit(true);
			}
		}
	}

	/** 配信用:コメントの画像・音声1件と、そのコメントがある投稿の id */
	public record MediaFile(int postId, int userId, String type, String fileName) {}

	public static MediaFile findMedia(int mediaId) throws SQLException {
	    String sql = "SELECT c.post_id, c.user_id, m.type, m.file_path FROM comment_media m "
	            + "JOIN comments c ON c.id = m.comment_id WHERE m.id = ?";
	    try (Connection conn = Db.get(); PreparedStatement ps = conn.prepareStatement(sql)) {
	        ps.setInt(1, mediaId);
	        try (ResultSet rs = ps.executeQuery()) {
	            return rs.next()
	                    ? new MediaFile(rs.getInt("post_id"), rs.getInt("user_id"),
	                            rs.getString("type"), rs.getString("file_path"))
	                    : null;
	        }
	    }
	}

	private static Comment map(ResultSet rs) throws SQLException {
		Comment c = new Comment();
		c.setId(rs.getInt("id"));
		c.setPost_id(rs.getInt("post_id"));
		c.setUser_id(rs.getInt("user_id"));
		c.setBody(rs.getString("body") == null ? "" : rs.getString("body"));
		c.setCreated_at(rs.getTimestamp("created_at").toLocalDateTime());
		c.setAuthor_user_name(rs.getString("author_user_name") == null ? "" : rs.getString("author_user_name"));
		c.setAuthor_user_mail(rs.getString("author_user_mail") == null ? "" : rs.getString("author_user_mail"));
		c.setAuthor_type(rs.getString("author_type"));
		c.setLike_count(rs.getInt("like_count"));
		c.setLiked(rs.getBoolean("liked"));
		return c;
	}
}