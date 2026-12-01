package saru.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

import saru.AccountType;
import saru.model.Search_history;

/** 検索履歴(search_history テーブル) */
public final class Search_historyDAO {
	private Search_historyDAO() {}

	/** 履歴の種類(search_history.type と同じ値) */
	public static final String TEXT = "text";   // 文字検索
	public static final String VOICE = "voice"; // 音声検索
	public static final String IMAGE = "image"; // 画像検索

	/** 1人あたり、これより古い履歴は自動で消す */
	private static final int KEEP = 100;

	/** 画面に出す件数の既定値 */
	private static final int DEFAULT_LIMIT = 20;

	private static final String SEARCH_HISTORY = """
		    SELECT sh.id,sh.user_id,sh.type,sh.keyword,sh.file_path,sh.duration_sec,sh.dhash,sh.mfcc,sh.searched_at,
		           u.user_name AS author_user_name,
		           u.user_mail AS author_user_mail,
		           u.account_type AS author_type
		    FROM search_history sh
		    JOIN users u ON u.id = sh.user_id
		    """;

	// ------------------------------------------------------------
	// 取得
	// ------------------------------------------------------------

	/** 自分の検索履歴(新しい順、既定の件数) */
	public static List<Search_history> find(int userId) throws SQLException {
		return find(userId, DEFAULT_LIMIT);
	}

	/** 自分の検索履歴(新しい順、件数を指定) */
	public static List<Search_history> find(int userId, int limit) throws SQLException {
		String sql = SEARCH_HISTORY
				+ " WHERE sh.user_id = ? ORDER BY sh.searched_at DESC, sh.id DESC LIMIT ?";
		try (Connection conn = Db.get(); PreparedStatement ps = conn.prepareStatement(sql)) {
			ps.setInt(1, userId);
			ps.setInt(2, limit);
			try (ResultSet rs = ps.executeQuery()) {
				List<Search_history> list = new ArrayList<>();
				while (rs.next()) list.add(map(rs));
				return list;
			}
		}
	}

	// ------------------------------------------------------------
	// 保存(検索を実行したときに呼ぶ)
	// ------------------------------------------------------------

	/** 文字検索を保存。同じ言葉を検索し直したときは、日時だけ新しくする */
	public static void saveText(int userId, String keyword) throws SQLException {
		String k = keyword == null ? "" : keyword.trim();
		if (k.isEmpty()) return;
		if (k.length() > 100) k = k.substring(0, 100); // keyword は VARCHAR(100)

		String sql = "INSERT INTO search_history (user_id, type, keyword) VALUES (?, 'text', ?)"
				+ " ON DUPLICATE KEY UPDATE searched_at = CURRENT_TIMESTAMP";
		try (Connection conn = Db.get()) {
			try (PreparedStatement ps = conn.prepareStatement(sql)) {
				ps.setInt(1, userId);
				ps.setString(2, k);
				ps.executeUpdate();
			}
			trim(conn, userId);
		}
	}

	/** 音声検索を保存(filePath・durationSec・mfcc は、ないときは null) */
	public static void saveVoice(int userId, String filePath, Integer durationSec, String mfcc)
			throws SQLException {
		String sql = "INSERT INTO search_history (user_id, type, file_path, duration_sec, mfcc)"
				+ " VALUES (?, 'voice', ?, ?, ?)";
		try (Connection conn = Db.get()) {
			try (PreparedStatement ps = conn.prepareStatement(sql)) {
				ps.setInt(1, userId);
				ps.setString(2, filePath);
				if (durationSec == null) ps.setNull(3, Types.INTEGER);
				else ps.setInt(3, durationSec);
				ps.setString(4, mfcc);
				ps.executeUpdate();
			}
			trim(conn, userId);
		}
	}

	/** 画像検索を保存(filePath・dhash は、ないときは null) */
	public static void saveImage(int userId, String filePath, Long dhash) throws SQLException {
		String sql = "INSERT INTO search_history (user_id, type, file_path, dhash)"
				+ " VALUES (?, 'image', ?, ?)";
		try (Connection conn = Db.get()) {
			try (PreparedStatement ps = conn.prepareStatement(sql)) {
				ps.setInt(1, userId);
				ps.setString(2, filePath);
				if (dhash == null) ps.setNull(3, Types.BIGINT);
				else ps.setLong(3, dhash);
				ps.executeUpdate();
			}
			trim(conn, userId);
		}
	}

	// ------------------------------------------------------------
	// 削除
	// ------------------------------------------------------------

	/** 履歴を1件消す(自分の履歴だけ)。消せたら true */
	public static boolean delete(int id, int userId) throws SQLException {
		try (Connection conn = Db.get();
				PreparedStatement ps = conn.prepareStatement(
						"DELETE FROM search_history WHERE id = ? AND user_id = ?")) {
			ps.setInt(1, id);
			ps.setInt(2, userId);
			return ps.executeUpdate() > 0;
		}
	}

	/** 自分の履歴を全部消す。消した件数を返す */
	public static int deleteAll(int userId) throws SQLException {
		try (Connection conn = Db.get();
				PreparedStatement ps = conn.prepareStatement(
						"DELETE FROM search_history WHERE user_id = ?")) {
			ps.setInt(1, userId);
			return ps.executeUpdate();
		}
	}

	// ------------------------------------------------------------
	// 内部の処理
	// ------------------------------------------------------------

	/** 新しい順に KEEP 件だけ残して、それより古い履歴を消す */
	private static void trim(Connection conn, int userId) throws SQLException {
		String sql = "DELETE FROM search_history WHERE user_id = ? AND id NOT IN ("
				+ " SELECT id FROM (SELECT id FROM search_history WHERE user_id = ?"
				+ " ORDER BY searched_at DESC, id DESC LIMIT ?) keep)";
		try (PreparedStatement ps = conn.prepareStatement(sql)) {
			ps.setInt(1, userId);
			ps.setInt(2, userId);
			ps.setInt(3, KEEP);
			ps.executeUpdate();
		}
	}

	private static Search_history map(ResultSet rs) throws SQLException {
		Search_history h = new Search_history();
		h.setId(rs.getInt("id"));
		h.setUserId(rs.getInt("user_id"));
		h.setType(rs.getString("type"));
		h.setKeyword(rs.getString("keyword"));       // 文字検索以外は null
		h.setFilePath(rs.getString("file_path"));    // ファイルがなければ null

		int duration = rs.getInt("duration_sec");
		h.setDurationSec(rs.wasNull() ? null : duration);

		long dhash = rs.getLong("dhash");
		h.setDhash(rs.wasNull() ? null : dhash);

		h.setMfcc(rs.getString("mfcc"));
		h.setSearchedAt(rs.getTimestamp("searched_at").getTime());

		h.setAuthorUser_name(rs.getString("author_user_name") == null ? "" : rs.getString("author_user_name"));
		h.setAuthorUser_mail(rs.getString("author_user_mail") == null ? "" : rs.getString("author_user_mail"));
		h.setAuthorType(AccountType.of(rs.getString("author_type")));
		return h;
	}
}