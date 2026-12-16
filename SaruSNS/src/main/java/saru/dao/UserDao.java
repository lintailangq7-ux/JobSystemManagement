package saru.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import saru.AccountType;
import saru.model.User;

/** users / follows テーブルの操作 */
public final class UserDao {
	private UserDao() {}

	// 一覧表示に必要な件数などをまとめて取る SELECT (最初の ? は見ている人の id)
	private static final String SELECT = """
			SELECT u.*,
			  (SELECT COUNT(*) FROM follows WHERE follower_id = u.id) AS following_count,
			  (SELECT COUNT(*) FROM follows WHERE followee_id = u.id) AS follower_count,
			  (SELECT COUNT(*) FROM posts WHERE user_id = u.id) AS post_count,
			  EXISTS(SELECT 1 FROM follows WHERE follower_id = ? AND followee_id = u.id) AS followed
			FROM users u
			""";

	/** ログイン確認用 */
	public record Credentials(int id, String password) {}

	/** ユーザー名の重複 */
	public static class DuplicateUsernameException extends Exception {
		private static final long serialVersionUID = 1L;
	}

	public static User findById(int viewerId, int id) throws SQLException {
		List<User> list = query(SELECT + " WHERE u.id = ?", viewerId, id);
		return list.isEmpty() ? null : list.get(0);
	}

	/** ユーザー名で探す (大文字小文字は区別しない) */
	public static User findByUsername(int viewerId, String username) throws SQLException {
		List<User> list = query(SELECT + " WHERE u.user_name = ?", viewerId, username);
		return list.isEmpty() ? null : list.get(0);
	}

	public static List<User> findAll(int viewerId) throws SQLException {
		return query(SELECT + " ORDER BY u.created_at DESC, u.id DESC", viewerId);
	}

	public static Credentials findCredentials(String userMail) throws SQLException {
		try (Connection conn = Db.get();
				PreparedStatement ps = conn.prepareStatement(
						"SELECT id, password FROM users WHERE user_mail = ?")) {
			ps.setString(1, userMail);
			try (ResultSet rs = ps.executeQuery()) {
				return rs.next()
						? new Credentials(rs.getInt("id"), rs.getString("password"))
						: null;
			}
		}
	}

	/** 新しいユーザーを登録して id を返す */
	public static int create(String userMail, String userName, AccountType type, String password)
			throws SQLException, DuplicateUsernameException {
		String sql = """
				INSERT INTO users (user_mail, password, user_name, bio, account_type, created_at)
				VALUES (?, ?, ?, '', ?, NOW())
				""";
		try (Connection conn = Db.get();
				PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
			ps.setString(1, userMail);
			ps.setString(2, password);
			ps.setString(3, userName);
			ps.setString(4, type.getKey());
			ps.executeUpdate();
			try (ResultSet keys = ps.getGeneratedKeys()) {
				keys.next();
				return keys.getInt(1);
			}
		} catch (SQLIntegrityConstraintViolationException e) {
			throw new DuplicateUsernameException();
		}
	}
	
	public static void setFollow(int followerId, int followeeId, boolean following) throws SQLException {
	    String sql = following
	            ? "INSERT IGNORE INTO follows (follower_id, followee_id) VALUES (?, ?)"
	            : "DELETE FROM follows WHERE follower_id = ? AND followee_id = ?";
	    try (Connection conn = Db.get(); PreparedStatement ps = conn.prepareStatement(sql)) {
	        ps.setInt(1, followerId);
	        ps.setInt(2, followeeId);
	        ps.executeUpdate();
	    }
	}
	
	public static boolean updateProfile(int id, String displayName, String bio, LocalDate birthday, String iconPath, String backgroundPath ) throws SQLException {
	    try (Connection conn = Db.get()) {
	        StringBuilder sql = new StringBuilder("UPDATE users SET ");
	        List<Object> params = new ArrayList<>();
	        boolean first = true;

	        if (displayName != null) {
	            sql.append("user_name = ?");
	            params.add(displayName);
	            first = false;
	        }
	        if (bio != null) {
	            if (!first) sql.append(", ");
	            sql.append("bio = ?");
	            params.add(bio);
	            first = false;
	        }
	        if (birthday != null) {
	            if (!first) sql.append(", ");
	            sql.append("birthday = ?");
	            params.add(birthday);
	            first = false;
	        }
	        if (iconPath != null) {
	            if (!first) sql.append(", ");
	            sql.append("icon_path = ?");
	            params.add(iconPath);
	            first = false;
	        }
	        if (backgroundPath != null) {
	            if (!first) sql.append(", ");
	            sql.append("background_path = ?");
	            params.add(backgroundPath);
	        }

	        if (params.isEmpty()) return false;
	        sql.append(" WHERE id = ?");
	        params.add(id);

	        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
	            for (int i = 0; i < params.size(); i++) {
	                ps.setObject(i + 1, params.get(i));
	            }
	            return ps.executeUpdate() > 0;
	        }
	    }
	}
	
	// UserDao に追加
	public static boolean rerollTypeIfDue(int userId, AccountType current, AccountType next)
	        throws SQLException {
	    String sql = "UPDATE users SET account_type = ?, type_changed_at = NOW() "
	               + "WHERE id = ? AND account_type = ? "
	               + "AND type_changed_at <= NOW() - INTERVAL 8 HOUR";
	    try (Connection con = Db.get();
	         PreparedStatement ps = con.prepareStatement(sql)) {
	        ps.setString(1, next.getKey());
	        ps.setInt(2, userId);
	        ps.setString(3, current.getKey());
	        return ps.executeUpdate() == 1;
	    }
	}



	
	public static boolean delete(int userId) throws SQLException {
	    try (Connection conn = Db.get();
	         PreparedStatement ps = conn.prepareStatement("DELETE FROM users WHERE id = ?")) {
	        ps.setInt(1, userId);
	        int rows = ps.executeUpdate();
	        return rows > 0;
	    }
	}
	
	public static String findIconPathById(int userId) throws SQLException {
		try (Connection conn = Db.get()) {
			String sql = "SELECT icon_path FROM users WHERE id = ?";
			try (PreparedStatement ps = conn.prepareStatement(sql)) {
				ps.setInt(1, userId);
				try (ResultSet rs = ps.executeQuery()) {
					if (rs.next()) {
						return rs.getString("icon_path");
					}
					return null;
				}
			}
		}
	}
	
	public static String findBackgroundPathById(int userId) throws SQLException {
	    try (Connection conn = Db.get()) {
	        String sql = "SELECT background_path FROM users WHERE id = ?";
	        try (PreparedStatement ps = conn.prepareStatement(sql)) {
	            ps.setInt(1, userId);
	            try (ResultSet rs = ps.executeQuery()) {
	                if (rs.next()) {
	                    return rs.getString("background_path");
	                }
	                return null;
	            }
	        }
	    }
	}

	/** フォローしていれば外し、していなければフォローする */
	public static void toggleFollow(int followerId, int followeeId) throws SQLException {
		try (Connection conn = Db.get()) {
			int deleted;
			try (PreparedStatement ps = conn.prepareStatement("DELETE FROM follows WHERE follower_id = ? AND followee_id = ?")) {
				ps.setInt(1, followerId);
				ps.setInt(2, followeeId);
				deleted = ps.executeUpdate();
			}
			if (deleted == 0) {
				try (PreparedStatement ps = conn.prepareStatement("INSERT IGNORE INTO follows (follower_id, followee_id) VALUES (?, ?)")) {
					ps.setInt(1, followerId);
					ps.setInt(2, followeeId);
					ps.executeUpdate();
				}
			}
		}
	}

	private static List<User> query(String sql, Object... params) throws SQLException {
		try (Connection conn = Db.get(); PreparedStatement ps = conn.prepareStatement(sql)) {
			for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
			try (ResultSet rs = ps.executeQuery()) {
				List<User> list = new ArrayList<>();
				while (rs.next()) list.add(map(rs));
				return list;
			}
		}
	}

	private static User map(ResultSet rs) throws SQLException {
	    User u = new User();
	    u.setId(rs.getInt("id"));
	    u.setUser_Mail(rs.getString("user_mail"));
	    u.setUser_Name(rs.getString("user_name"));
	    u.setBio(rs.getString("bio"));
	    u.setIconPath(rs.getString("icon_path"));
	    u.setBackgroundPath(rs.getString("background_path")); // ✅ 追加
	    u.setType(AccountType.of(rs.getString("account_type")));
	    u.setCreatedAt(rs.getTimestamp("created_at").toLocalDateTime());
	    u.setFollowingCount(rs.getInt("following_count"));
	    u.setFollowerCount(rs.getInt("follower_count"));
	    u.setPostCount(rs.getInt("post_count"));
	    u.setFollowedByViewer(rs.getBoolean("followed"));
	    return u;
	}


	
	
}
