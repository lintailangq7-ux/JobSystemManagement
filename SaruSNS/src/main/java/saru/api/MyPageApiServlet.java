package saru.api;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;

import saru.Config;
import saru.dao.PostDao;
import saru.dao.UserDao;
import saru.model.Post;
import saru.model.User;

@MultipartConfig(maxFileSize = 5 * 1024 * 1024) // アイコンは5MBまで
@WebServlet("/api/mypage/*")
public class MyPageApiServlet extends HttpServlet {
	private static final long serialVersionUID = 1L;
	private Config config;
	private Path uploadRoot;

	@Override
	public void init() throws ServletException {
		try {
			config = Config.load(getServletContext());
			uploadRoot = config.uploadDir.resolve("icons");
			Files.createDirectories(uploadRoot);
		} catch (IOException e) {
			throw new ServletException(e);
		}
	}

	@Override
	protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
		request.setCharacterEncoding("UTF-8");
		Integer viewerId = (Integer) request.getAttribute("apiUserId");
		if (viewerId == null) {
			ApiJson.error(response, 401, "ログインが必要です");
			return;
		}

		String path = request.getPathInfo() == null ? "" : request.getPathInfo().substring(1);
		int targetUserId;
		if (path.isBlank()) {
			targetUserId = viewerId; // パス指定なし → 自分
		} else {
			try {
				targetUserId = Integer.parseInt(path); // ID指定 → その人
			} catch (NumberFormatException e) {
				ApiJson.error(response, 400, "無効なユーザーIDです");
				return;
			}
		}

		try {
			User user = UserDao.findById(viewerId, targetUserId);
			if (user == null) {
				ApiJson.error(response, 404, "ユーザーが見つかりません");
				return;
			}
			String viewerType = PostDao.accountType(viewerId);
			// 見てよい投稿だけ(公開範囲は PostDao.byUser が確認する)
			List<Post> posts = PostDao.byUser(viewerId, targetUserId);

			// 自分のときだけ、メールアドレスも入れる。他人には入れない
			String userJson = targetUserId == viewerId ? ApiJson.user(user) : ApiJson.publicUser(user);
			ApiJson.write(response, 200, "{\"user\":" + userJson
					+ ",\"posts\":" + ApiJson.posts(posts, viewerId, viewerType) + "}");
		} catch (SQLException e) {
			throw new ServletException(e);
		}
	}

	@Override
	protected void doPost(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
		req.setCharacterEncoding("UTF-8");
		Integer userId = (Integer) req.getAttribute("apiUserId");

		if (userId == null) {
			ApiJson.error(res, 401, "ログインが必要です");
			return;
		}

		String path = req.getPathInfo() == null ? "" : req.getPathInfo().substring(1);
		if (!path.isBlank()) {
			ApiJson.error(res, 403, "自分のプロフィール以外は編集できません");
			return;
		}

		String displayName = trim(req.getParameter("displayName"));
		String bio = trim(req.getParameter("bio"));
		String iconPath = null;

		// ✅ アイコン画像の受信と保存
		Part iconPart = req.getPart("icon");
		if (iconPart != null && iconPart.getSize() > 0) {
			String ext = getExtension(iconPart.getSubmittedFileName());
			if (!List.of("jpg", "jpeg", "png", "gif").contains(ext.toLowerCase())) {
				ApiJson.error(res, 400, "アイコン画像は jpg/png/gif のみ対応です");
				return;
			}
			String fileName = UUID.randomUUID() + "." + ext;
			Path file = uploadRoot.resolve(fileName);
			try (InputStream in = iconPart.getInputStream()) {
				Files.copy(in, file);
			}
			iconPath = fileName; // ファイル名だけをDBに保存
		}

		// ✅ バリデーション
		if (displayName == null || displayName.isBlank()) {
			ApiJson.error(res, 400, "アカウント名を入力してください");
			return;
		}
		if (displayName.length() > 50) {
			ApiJson.error(res, 400, "アカウント名は50文字までです");
			return;
		}
		if (bio != null && bio.length() > 200) {
			ApiJson.error(res, 400, "ひとことは200文字までです");
			return;
		}

		// ✅ DB更新
		try {
			boolean ok = UserDao.updateProfile(userId, displayName, bio, iconPath);
			if (!ok) {
				ApiJson.error(res, 404, "更新に失敗しました");
				return;
			}
			User updated = UserDao.findById(userId, userId);
			ApiJson.write(res, 200, "{\"ok\":true,\"user\":" + ApiJson.user(updated) + "}");
		} catch (Exception e) {
			throw new ServletException(e);
		}
	}

	private static String trim(String s) {
		return s == null ? null : s.trim();
	}

	private static String getExtension(String name) {
		if (name == null) return "jpg";
		int i = name.lastIndexOf('.');
		return i < 0 ? "jpg" : name.substring(i + 1).toLowerCase();
	}
}
