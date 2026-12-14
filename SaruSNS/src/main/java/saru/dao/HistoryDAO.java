package saru.dao;

import java.sql.SQLException;
import java.util.List;

import saru.model.Post;

public final class HistoryDAO {
	private HistoryDAO() {}

	/** 履歴の種類 */
	public static final int VIEW = 1;      // 閲覧
	public static final int LIKE = 2;      // いいね
	public static final int BOOKMARK = 3;  // ブックマーク

	// 共通の列(PostDao.SELECT と同じ。1つ目の ? は liked 判定用の「見ている人のid」)
	private static final String BASE_COLUMNS = """
			SELECT p.id, p.user_id, p.body, p.created_at,
			       u.user_name AS author_user_name,
			       u.user_mail AS author_user_mail,
			       u.account_type AS author_type,
			       u.icon_path AS author_icon,
			       (SELECT COUNT(*) FROM likes WHERE post_id = p.id) AS like_count,
			       EXISTS(SELECT 1 FROM likes WHERE post_id = p.id AND user_id = ?) AS liked,
			       (SELECT COUNT(*) FROM comments WHERE post_id = p.id) AS reply_count
			""";

	// 閲覧履歴(view_history)
	private static final String SELECT_VIEW_HISTORY = BASE_COLUMNS + """
			FROM view_history h
			JOIN posts p ON p.id = h.post_id
			JOIN users u ON u.id = p.user_id
			WHERE h.user_id = ? AND
			""" + PostDao.VISIBLE + """
			ORDER BY h.viewed_at DESC, p.id DESC
			LIMIT 100
			""";

	// いいね(likes)
	private static final String SELECT_LIKED = BASE_COLUMNS + """
			FROM likes l
			JOIN posts p ON p.id = l.post_id
			JOIN users u ON u.id = p.user_id
			WHERE l.user_id = ? AND
			""" + PostDao.VISIBLE + """
			ORDER BY l.created_at DESC, p.id DESC
			LIMIT 100
			""";

	// ブックマーク(bookmarks)
	private static final String SELECT_BOOKMARKS = BASE_COLUMNS + """
			FROM bookmarks b
			JOIN posts p ON p.id = b.post_id
			JOIN users u ON u.id = p.user_id
			WHERE b.user_id = ? AND
			""" + PostDao.VISIBLE + """
			ORDER BY b.created_at DESC, p.id DESC
			LIMIT 100
			""";

	// ? は4つ:①liked判定 ②履歴の持ち主 ③④VISIBLE(見ている人のid×2)
	// 自分の履歴を見るので、4つとも同じ userId

	/** 閲覧履歴 */
	public static List<Post> findViewHistory(int userId) throws SQLException {
		return PostDao.query(SELECT_VIEW_HISTORY, userId, userId, userId, userId);
	}

	/** いいねした投稿 */
	public static List<Post> findLiked(int userId) throws SQLException {
		return PostDao.query(SELECT_LIKED, userId, userId, userId, userId);
	}

	/** ブックマークした投稿 */
	public static List<Post> findBookmarks(int userId) throws SQLException {
		return PostDao.query(SELECT_BOOKMARKS, userId, userId, userId, userId);
	}

	/** 種類(1=閲覧 2=いいね 3=ブックマーク)で振り分け。不正な種類は null */
	public static List<Post> find(int userId, int type) throws SQLException {
		return switch (type) {
			case VIEW -> findViewHistory(userId);
			case LIKE -> findLiked(userId);
			case BOOKMARK -> findBookmarks(userId);
			default -> null;
		};
	}
}