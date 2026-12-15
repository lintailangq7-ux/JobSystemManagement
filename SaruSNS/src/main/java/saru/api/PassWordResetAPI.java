package saru.api;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.SQLException;
import java.util.HexFormat;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import saru.dao.PassWordDAO;

/**
 * メールのリンクから、新しいパスワードを設定するAPI
 * POST /api/password/reset   パラメータ: token, password
 */
@WebServlet("/api/password/reset")
public class PassWordResetAPI extends HttpServlet {
	private static final long serialVersionUID = 1L;

	private static final int MIN_LENGTH = 8;

	@Override
	protected void doPost(HttpServletRequest req, HttpServletResponse res)
			throws ServletException, IOException {

		req.setCharacterEncoding("UTF-8");
		String token = req.getParameter("token");
		String password = req.getParameter("password");

		if (token == null || token.isBlank()) {
			ApiJson.error(res, 400, "リンクが正しくありません");
			return;
		}
		if (password == null || password.length() < MIN_LENGTH) {
			ApiJson.error(res, 400, "パスワードは" + MIN_LENGTH + "文字以上で入力してください");
			return;
		}

		try {
			// トークンを確認(DBにはハッシュで保存されている)
			Integer userId = PassWordDAO.findUserIdByToken(PassWordAPI.hash(token));
			if (userId == null) {
				ApiJson.error(res, 400, "リンクが無効か、期限が切れています。もう一度メールを送信してください");
				return;
			}

			// いま保存されているパスワードの形式に合わせて、新しいパスワードを作る
			String current = PassWordDAO.findPasswordById(userId);
			String toSave = encodeLikeCurrent(password, current);

			// パスワードを更新して、トークンを削除
			PassWordDAO.updatePasswordAndDeleteTokens(userId, toSave);

			res.setStatus(HttpServletResponse.SC_OK);
			res.setContentType("application/json; charset=UTF-8");
			res.getWriter().write("{\"message\":\"パスワードを変更しました\"}");

		} catch (SQLException e) {
			throw new ServletException(e);
		} catch (Exception e) {
			// 原因をコンソールに出して、画面にはエラーを返す
			e.printStackTrace();
			ApiJson.error(res, 500, "パスワードを変更できませんでした");
		}
	}

	/**
	 * 登録時と「同じ形式」で保存するため、いま保存されている値の形を見て決める。
	 *  - 64桁の16進数           → SHA-256(ソルトなし)
	 *  - $2a$ / $2b$ / $2y$ で始まる → BCrypt(ライブラリが必要なので、ここでは未対応)
	 *  - それ以外               → 平文
	 */
	private static String encodeLikeCurrent(String raw, String current) throws Exception {
		if (current != null && current.matches("\\$2[aby]\\$.*")) {
			throw new IllegalStateException(
				"BCrypt で保存されています。登録で使っている BCrypt の処理に置き換えてください");
		}
		if (current != null && current.matches("[0-9a-fA-F]{64}")) {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			String hex = HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
			boolean upper = current.equals(current.toUpperCase()) && !current.equals(current.toLowerCase());
			return upper ? hex.toUpperCase() : hex;
		}
		return raw;
	}
}
