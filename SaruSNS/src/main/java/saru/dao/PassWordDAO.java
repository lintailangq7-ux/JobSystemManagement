package saru.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;

import saru.model.PassWord;

public class PassWordDAO {

	// メールアドレスでユーザーを検索(登録がなければ null)
	public static PassWord findMail(String userMail) throws SQLException {
		String sql = "SELECT id, user_mail FROM users WHERE user_mail = ?";

		try (Connection conn = Db.get();
			 PreparedStatement ps = conn.prepareStatement(sql)) {

			ps.setString(1, userMail);

			try (ResultSet rs = ps.executeQuery()) {
				if (rs.next()) {
					return new PassWord(
						rs.getInt("id"),
						rs.getString("user_mail")
					);
				}
				return null;
			}
		}
	}

	// 再設定トークンを保存(そのユーザーの古いトークンは消す)
	public static void saveToken(int userId, String tokenHash, LocalDateTime expiresAt)
			throws SQLException {

		String deleteSql = "DELETE FROM password_reset_tokens WHERE user_id = ?";
		String insertSql = "INSERT INTO password_reset_tokens "
				+ "(user_id, token_hash, expires_at) VALUES (?, ?, ?)";

		try (Connection conn = Db.get()) {
			try (PreparedStatement del = conn.prepareStatement(deleteSql)) {
				del.setInt(1, userId);
				del.executeUpdate();
			}
			try (PreparedStatement ins = conn.prepareStatement(insertSql)) {
				ins.setInt(1, userId);
				ins.setString(2, tokenHash);
				ins.setTimestamp(3, Timestamp.valueOf(expiresAt));
				ins.executeUpdate();
			}
		}
	}

	// トークンからユーザーIDを取得(期限切れ・存在しないときは null)
	public static Integer findUserIdByToken(String tokenHash) throws SQLException {
		String sql = "SELECT user_id FROM password_reset_tokens "
				+ "WHERE token_hash = ? AND expires_at > NOW()";

		try (Connection conn = Db.get();
			 PreparedStatement ps = conn.prepareStatement(sql)) {
			ps.setString(1, tokenHash);
			try (ResultSet rs = ps.executeQuery()) {
				return rs.next() ? rs.getInt("user_id") : null;
			}
		}
	}

	// パスワードを更新し、そのユーザーのトークンをすべて削除(1回使い切り)
	// ※ passwordHash は、登録・ログインと同じ方式でハッシュ化済みの値
	public static void updatePasswordAndDeleteTokens(int userId, String passwordHash)
			throws SQLException {

		String updateSql = "UPDATE users SET password = ? WHERE id = ?";
		String deleteSql = "DELETE FROM password_reset_tokens WHERE user_id = ?";

		try (Connection conn = Db.get()) {
			conn.setAutoCommit(false);
			try (PreparedStatement up = conn.prepareStatement(updateSql);
				 PreparedStatement del = conn.prepareStatement(deleteSql)) {

				up.setString(1, passwordHash);
				up.setInt(2, userId);
				up.executeUpdate();

				del.setInt(1, userId);
				del.executeUpdate();

				conn.commit();
			} catch (SQLException e) {
				conn.rollback();
				throw e;
			}
		}
	}

	// いま保存されているパスワード(ハッシュの形式を調べるために使う)
	public static String findPasswordById(int userId) throws SQLException {
		try (Connection conn = Db.get();
			 PreparedStatement ps = conn.prepareStatement(
					 "SELECT password FROM users WHERE id = ?")) {
			ps.setInt(1, userId);
			try (ResultSet rs = ps.executeQuery()) {
				return rs.next() ? rs.getString("password") : null;
			}
		}
	}
}