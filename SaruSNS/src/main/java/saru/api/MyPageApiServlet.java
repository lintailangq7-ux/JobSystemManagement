package saru.api;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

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

@MultipartConfig(maxFileSize = 5 * 1024 * 1024, maxRequestSize = 6 * 1024 * 1024) // アイコンは5MBまで
@WebServlet("/api/mypage/*")
public class MyPageApiServlet extends HttpServlet {
	private static final long serialVersionUID = 1L;
	private static final long MAX_ICON = 5L * 1024 * 1024;

	/** 画像・音声・アイコンの保存先(PostsApiServlet と同じ) */
	private Path uploadRoot;

	@Override
	public void init() throws ServletException {
		try {
			uploadRoot = Config.load(getServletContext()).uploadDir; // フォルダは、保存するときに作る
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
			List<Post> posts = PostDao.byUser(viewerId, targetUserId); // 公開範囲は PostDao が確認する

			// 自分のときだけ、メールアドレスも入れる。他人には入れない
			String userJson = targetUserId == viewerId ? ApiJson.user(user) : ApiJson.publicUser(user);
			ApiJson.write(response, 200, "{\"user\":" + userJson
					+ ",\"posts\":" + ApiJson.posts(posts, viewerId, viewerType) + "}");
		} catch (SQLException e) {
			throw new ServletException(e);
		}
	}

	/** プロフィール編集。文字だけ(フォーム形式)でも、アイコン付き(multipart)でも受け取る */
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
		String birthdayStr = req.getParameter("birthday");
		LocalDate birthday = null;
		if (birthdayStr != null && !birthdayStr.isEmpty()) {
		    // T以降の時間部分を削除
		    if (birthdayStr.contains("T")) {
		        birthdayStr = birthdayStr.split("T")[0];
			    try {
			        birthday = LocalDate.parse(birthdayStr.trim());
			    } catch (java.time.format.DateTimeParseException e) {
			        ApiJson.error(res, 400, "生年月日の形式が正しくありません");
			        return;
			    }
			    if (birthday.isAfter(LocalDate.now()) || birthday.isBefore(LocalDate.of(1900, 1, 1))) {
			        ApiJson.error(res, 400, "生年月日が正しくありません");
			        return;
			    }
		}
	}

		// ① 先に入力を確認する(ファイルを保存する前に)
		if (displayName == null || displayName.isBlank()) {
			ApiJson.error(res, 400, "アカウント名を入力してください");
			return;
		}
		if (displayName.codePointCount(0, displayName.length()) > 50) {
			ApiJson.error(res, 400, "アカウント名は50文字までです");
			return;
		}
		if (bio != null && bio.codePointCount(0, bio.length()) > 200) {
			ApiJson.error(res, 400, "ひとことは200文字までです");
			return;
		}

		// ② アイコンの確認と保存(multipart で、icon が付いているときだけ)
		String ct = req.getContentType();
		boolean multipart = ct != null && ct.toLowerCase(Locale.ROOT).startsWith("multipart/");
		byte[] iconData = null;
		String iconExt = null;
		byte[] bgData = null;
		String bgExt = null;
		if (multipart) {
		    Part iconPart;
		    Part bgPart;
		    try {
		        iconPart = req.getPart("icon");
		        bgPart = req.getPart("background");
		    } catch (IllegalStateException e) {
		        ApiJson.error(res, 413, "画像は5MBまでです");
		        return;
		    }
		    if (iconPart != null && iconPart.getSize() > 0) {
		        iconData = iconPart.getInputStream().readAllBytes();
		        if (iconData.length > MAX_ICON) {
		            ApiJson.error(res, 400, "アイコン画像は5MBまでです");
		            return;
		        }
		        iconExt = imageExtension(iconData);
		        if (iconExt == null) {
		            ApiJson.error(res, 400, "アイコン画像は jpg / png / gif のみ使えます");
		            return;
		        }
		    }
		    // ✅ 背景画像の処理を追加
		    if (bgPart != null && bgPart.getSize() > 0) {
		        bgData = bgPart.getInputStream().readAllBytes();
		        if (bgData.length > MAX_ICON) {
		            ApiJson.error(res, 400, "背景画像は5MBまでです");
		            return;
		        }
		        bgExt = imageExtension(bgData);
		        if (bgExt == null) {
		            ApiJson.error(res, 400, "背景画像は jpg / png / gif のみ使えます");
		            return;
		        }
		    }
		}

		Path newIcon = null;
		Path newBg = null;
		try {
		    String iconPath = null;
		    String bgPath = null;
		    if (iconData != null) {
		        newIcon = newFile("icons", iconExt);
		        Files.write(newIcon, iconData);
		        iconPath = newIcon.getFileName().toString();
		    }
		    // ✅ 背景画像を保存
		    if (bgData != null) {
		        newBg = newFile("backgrounds", bgExt);
		        Files.write(newBg, bgData);
		        bgPath = newBg.getFileName().toString();
		    }

		    // ✅ DB更新：背景パスも渡す
		    String oldIcon = UserDao.findIconPathById(userId);
		    String oldBg = UserDao.findBackgroundPathById(userId);
		    if (!UserDao.updateProfile(userId, displayName, bio, birthday, iconPath, bgPath)) {
		        deleteQuietly(newIcon);
		        deleteQuietly(newBg);
		        ApiJson.error(res, 404, "更新に失敗しました");
		        return;
		    }
		    // ✅ 古いアイコン削除
		    if (newIcon != null && oldIcon != null && !oldIcon.isBlank()) {
		        Path dir = uploadRoot.resolve("icons").normalize();
		        Path old = dir.resolve(oldIcon).normalize();
		        if (old.startsWith(dir)) deleteQuietly(old);
		    }
		    // ✅ 古い背景画像削除
		    if (newBg != null && oldBg != null && !oldBg.isBlank()) {
		        Path dir = uploadRoot.resolve("backgrounds").normalize();
		        Path old = dir.resolve(oldBg).normalize();
		        if (old.startsWith(dir)) deleteQuietly(old);
		    }

		    User updated = UserDao.findById(userId, userId);
		    ApiJson.write(res, 200, "{\"ok\":true,\"user\":" + ApiJson.user(updated) + "}");
		} catch (SQLException | IOException | RuntimeException e) {
		    deleteQuietly(newIcon);
		    deleteQuietly(newBg);
		    throw new ServletException(e);
		}
	}

	// ---------- PostsApiServlet と同じ作り ----------

	private Path newFile(String folder, String ext) throws IOException {
		Path dir = uploadRoot.resolve(folder);
		Files.createDirectories(dir);
		return dir.resolve(UUID.randomUUID() + "." + ext);
	}

	/** 画像の中身を見て、拡張子を決める(jpg / png / gif 以外は null) */
	private static String imageExtension(byte[] data) throws IOException {
		try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
			Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
			if (!readers.hasNext()) return null;
			ImageReader reader = readers.next();
			try {
				return switch (reader.getFormatName().toLowerCase(Locale.ROOT)) {
					case "jpeg" -> "jpg";
					case "png" -> "png";
					case "gif" -> "gif";
					default -> null;
				};
			} finally {
				reader.dispose();
			}
		}
	}

	private static void deleteQuietly(Path p) {
		if (p == null) return;
		try {
			Files.deleteIfExists(p);
		} catch (IOException ignored) {
			// 消せなくても、結果には影響しない
		}
	}

	private static String trim(String s) {
		return s == null ? null : s.trim();
	}
}