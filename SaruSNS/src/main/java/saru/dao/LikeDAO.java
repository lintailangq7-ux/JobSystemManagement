package saru.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

public final class LikeDAO {
	private LikeDAO() {}

	/** いいねの登録(liked=true)・解除(liked=false)。同じ操作を2回しても大丈夫 */
	public static void set(int userId, int postId, boolean liked) throws SQLException {
		String sql = liked
				? "INSERT IGNORE INTO likes (user_id, post_id) VALUES (?, ?)"
				: "DELETE FROM likes WHERE user_id = ? AND post_id = ?";
		try (Connection conn = Db.get(); PreparedStatement ps = conn.prepareStatement(sql)) {
			ps.setInt(1, userId);
			ps.setInt(2, postId);
			ps.executeUpdate();
		}
	}
}