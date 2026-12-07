package saru.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import saru.model.Comment;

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
//
	/** 投稿のコメント一覧(古い順)。viewerId は「いいね済みか」の判定に使う */
	public static  List<Comment> findCommentList(int viewerId, int postId) throws SQLException {
		String sql = SELECT + "LEFT JOIN comment_likes cl ON cl.comment_id = c.id"
							 + " WHERE c.post_id = ? ORDER BY c.created_at DESC, c.id DESC";
		
		String oldsql = SELECT + "LEFT JOIN comment_likes cl ON cl.comment_id = c.id"
				 + " WHERE c.post_id = ? ORDER BY c.created_at ASC, c.id ASC";

		try (Connection conn = Db.get(); PreparedStatement ps = conn.prepareStatement(sql)) {
			ps.setInt(1, viewerId);
			ps.setInt(2, postId);
			try (ResultSet rs = ps.executeQuery()) {
				List<Comment> list = new ArrayList<>();
				while (rs.next()) list.add(map(rs));
				return list;
			}
		}
	}

	/** コメント作成。作ったコメントの id を返す ｓ*/
	public static boolean create(int postId, int userId, String body) throws SQLException {
		String sql = "INSERT INTO comments (post_id, user_id, body) VALUES (?, ?, ?)";
		try (Connection conn = Db.get();
				PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
			ps.setInt(1, postId);
			ps.setInt(2, userId);
			ps.setString(3, body);
			ps.executeUpdate();
			try (ResultSet keys = ps.getGeneratedKeys()) {
				keys.next();
				return keys.getBoolean(1);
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