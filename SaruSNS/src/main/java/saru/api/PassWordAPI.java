package saru.api;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

import jakarta.mail.MessagingException;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import saru.dao.PassWordDAO;
import saru.model.MailUtil;
import saru.model.PassWord;

/**
 * パスワード再設定メールを送るAPI
 * POST /api/password   パラメータ: email
 */
@WebServlet("/api/password")
public class PassWordAPI extends HttpServlet {
	private static final long serialVersionUID = 1L;

	// トークンの有効期限(分)
	private static final int EXPIRE_MINUTES = 30;

	// メールのリンク(GET /api/password?token=...)を開いたときに、再設定ページを表示する
	// forward はフィルターを通らないので、/api/password と同じ扱いで表示できる
	@Override
	protected void doGet(HttpServletRequest req, HttpServletResponse res)
			throws ServletException, IOException {

		// ロゴ画像の配信: GET /api/password?logo=1
		if (req.getParameter("logo") != null) {
			String[] paths = {
				"/images/sansalutalk_logo_head_text_transparent.png",
				"/images/png/sansalutalk_logo_head_text_transparent.png"
			};
			for (String path : paths) {
				try (java.io.InputStream in = getServletContext().getResourceAsStream(path)) {
					if (in != null) {
						res.setContentType("image/png");
						in.transferTo(res.getOutputStream());
						return;
					}
				}
			}
			res.sendError(404);
			return;
		}

		req.getRequestDispatcher("/reset-password.html").forward(req, res);
	}
	@Override
	protected void doPost(HttpServletRequest req, HttpServletResponse res)
			throws ServletException, IOException {

		req.setCharacterEncoding("UTF-8");
		String userMail = req.getParameter("email");

		if (userMail == null || userMail.isBlank()) {
			ApiJson.error(res, 400, "メールアドレスを入力してください");
			return;
		}
		userMail = userMail.trim();

		try {
			PassWord pa = PassWordDAO.findMail(userMail);

			// 登録されているときだけ、トークンを作ってメールを送る
			if (pa != null) {
				String token = createToken();

				PassWordDAO.saveToken(
					pa.getId(),
					hash(token),
					LocalDateTime.now().plusMinutes(EXPIRE_MINUTES)
				);

				String body = "パスワード再設定のご依頼を受け付けました。\n"
						+ "下のURLから、" + EXPIRE_MINUTES + "分以内に再設定してください。\n\n"
						+ resetBaseUrl(req) + "?token=" + token + "\n\n"
						+ "心当たりがない場合は、このメールを破棄してください。";

				MailUtil.send(pa.getUser_Mail(),
						"【さんさるトーク】パスワード再設定のご案内", body);
			}

			// 登録の有無に関わらず、同じ返事を返す(登録の有無を外に漏らさないため)
			res.setStatus(HttpServletResponse.SC_OK);
			res.setContentType("application/json; charset=UTF-8");
			res.getWriter().write(
				"{\"message\":\"登録されているメールアドレスの場合、再設定メールを送信しました\"}");

		} catch (SQLException | MessagingException e) {
			throw new ServletException(e);
		}
	}

	/**
	 * メールのリンクの基準URL。
	 *  1) 環境変数 / VM引数 RESET_BASE_URL があればそれを使う(例: http://192.168.0.5:8080/sarusns/api/password)
	 *  2) なければ、アプリがこのAPIを呼んだときのホスト名で作る
	 *     (エミュレーターなら 10.0.2.2、実機ならPCのIPアドレスになり、そのまま開ける)
	 */
	private static String resetBaseUrl(HttpServletRequest req) {
		String v = System.getenv("RESET_BASE_URL");
		if (v == null || v.isBlank()) {
			v = System.getProperty("RESET_BASE_URL");
		}
		if (v != null && !v.isBlank()) {
			return v.trim();
		}
		return req.getScheme() + "://" + req.getServerName() + ":" + req.getServerPort()
				+ req.getContextPath() + "/api/password";
	}

	// 推測できないトークンを作る
	static String createToken() {
		byte[] bytes = new byte[32];
		new SecureRandom().nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	// DBにはハッシュ化して保存する
	static String hash(String token) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(
				md.digest(token.getBytes(StandardCharsets.UTF_8)));
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}
}