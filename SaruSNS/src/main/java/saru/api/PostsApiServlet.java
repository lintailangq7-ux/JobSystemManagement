package saru.api;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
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
import saru.model.Post;

@MultipartConfig(maxFileSize = 20 * 1024 * 1024, maxRequestSize = 70 * 1024 * 1024)
@WebServlet("/api/posts/*")
public class PostsApiServlet extends HttpServlet {
	// ...(今ある doGet などは、そのまま)...

	private static final Set<String> VISIBILITIES = Set.of("public", "followers", "private");
	private static final Set<String> AUDIO_EXT = Set.of("wav", "mp3", "m4a", "aac", "ogg");
	private static final long MAX_IMAGE = 5L * 1024 * 1024;
	private static final long MAX_AUDIO = 20L * 1024 * 1024; // ★追加:音声は20MBまで
	private static final int MAX_BODY = 400;
	private Config config;

	/** 画像・音声の保存先。 */
	private Path uploadRoot;
	
	private static final class Candidate {
	    final String fileName;
	    final String keyword;
	    final long dhash;

	    Candidate(String fileName, String keyword, long dhash) {
	        this.fileName = fileName;
	        this.keyword = keyword;
	        this.dhash = dhash;
	    }
	}
	private List<Candidate> candidates = List.of();

	public void init() throws ServletException {
	    try {
	        this.config = Config.load(getServletContext());
	        this.uploadRoot = config.uploadDir;

	        // ✅ OSを判定してパスを自動切り替え
	        String os = System.getProperty("os.name").toLowerCase();
	        boolean isWindows = os.startsWith("windows");
	        
	        // ✅ 環境ごとに正しいパスを設定
	        String candidateRoot = isWindows
	            ? "C:/Users/246133/sanzaru-sns-uploads/candidates"  // ← ローカル
	            : "/var/www/html/media/images/candidates";             // ← サーバー

	        Path dir = Paths.get(candidateRoot);
	        System.out.println("[AutoTag] OS: " + os);
	        System.out.println("[AutoTag] パス: " + dir);
	        System.out.println("[AutoTag] 存在: " + Files.exists(dir));

	        List<Candidate> list = new ArrayList<>();

	        String[][] defs = {
	            {"sports.jpg", "スポーツ"},
	            {"entame.jpg", "エンタメ"},
	            {"game.jpg", "ゲーム"},
	            {"news.jpg", "ニュース"},
	            {"ryokou.jpg", "旅行"},
	            {"tpicJapan.jpg", "トレンド"},
	            {"Yama.png", "山"},
	            {"PayPayDome.png", "野球"},
	            {"food.jpg", "料理"},
	        };

	        for (String[] d : defs) {
	            Path file = dir.resolve(d[0]);
	            System.out.println("[AutoTag] 確認: " + file);
	            
	            if (Files.exists(file)) {
	                BufferedImage img = ImageIO.read(file.toFile());
	                if (img != null) {
	                    long h = ImageHash.dHash(img);
	                    list.add(new Candidate(d[0], d[1], h));
	                    System.out.println("[AutoTag] ✅ " + d[0] + " → " + d[1] + " (dHash=" + h + ")");
	                } else {
	                    System.out.println("[AutoTag] ❌ 読み込めない: " + file);
	                }
	            } else {
	                System.out.println("[AutoTag] ❌ 存在しない: " + file);
	            }
	        }

	        this.candidates = List.copyOf(list);
	        System.out.println("[AutoTag] ✅ 候補数: " + candidates.size());

	    } catch (IOException e) {
	        throw new ServletException(e);
	    }
	}



	
	

	@Override
	protected void doGet(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
	    Integer viewerId = (Integer) req.getAttribute("apiUserId");
	    String path = req.getPathInfo() == null ? "" : req.getPathInfo().substring(1);
	    
	    try {
	        String viewerType = PostDao.accountType(viewerId);
	        
	        if (path.isEmpty()) {
	            boolean homeOnly = "true".equals(req.getParameter("homeOnly"));
	            int limit = Math.max(1, Math.min(50, intParam(req.getParameter("limit"), 20))); // 1〜50件(既定は20)
	            int before = Math.max(0, intParam(req.getParameter("before"), 0));            // この id より古いもの

	            // 1件多く取って、続きがあるかを調べる
	            List<Post> rows = PostDao.timeline(viewerId, homeOnly, before, limit + 1);
	            boolean hasMore = rows.size() > limit;
	            List<Post> posts = hasMore ? rows.subList(0, limit) : rows;

	            ApiJson.write(res, 200,
	                "{\"homeOnly\":" + homeOnly
	                + ",\"hasMore\":" + hasMore
	                + ",\"posts\":" + ApiJson.posts(posts, viewerId, viewerType) + "}");
	        } else {
	            // ✅ 詳細取得: /api/posts/{postId}
	            int postId;
	            try {
	                postId = Integer.parseInt(path);
	            } catch (NumberFormatException e) {
	                ApiJson.error(res, 400, "無効な投稿IDです");
	                return;
	            }
	            Post post = PostDao.findById(viewerId, postId);
	            if (post == null) {
	                ApiJson.error(res, 404, "投稿が見つかりません");
	                return;
	            }
	            List<PostDao.MediaRow> mediaList = PostDao.mediaOf(postId);
	            ApiJson.write(res, 200, ApiJson.post(post, viewerId, viewerType));
	        }
	    } catch (SQLException e) {
	        throw new ServletException(e);
	    }
	}

	@Override
	protected void doPost(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {

		req.setCharacterEncoding("UTF-8");
		Integer userId = (Integer) req.getAttribute("apiUserId");

		String pathInfo = req.getPathInfo();
		if (pathInfo != null && pathInfo.length() > 1) { // POST /api/posts/12 は編集
			updatePost(req, res, userId, pathInfo.substring(1));
			return;
		}

		String ct = req.getContentType();
		if (ct == null || !ct.startsWith("multipart/")) {
			ApiJson.error(res, 400, "multipart/form-data で送ってください");
			return;
		}
		String body = trim(req.getParameter("body"));
		String visibility = trim(req.getParameter("visibility"));
		if (visibility.isEmpty()) visibility = "public";
		if (!VISIBILITIES.contains(visibility)) {
			ApiJson.error(res, 400, "公開範囲が正しくありません");
			return;
		}
		if (body.codePointCount(0, body.length()) > MAX_BODY) {
			ApiJson.error(res, 400, "本文は" + MAX_BODY + "文字までです");
			return;
		}

		List<Part> imageParts;
		List<Part> audioParts;
		try {
			imageParts = req.getParts().stream()
					.filter(p -> "images".equals(p.getName()) && p.getSize() > 0)
					.toList();
			audioParts = req.getParts().stream()
					.filter(p -> "audios".equals(p.getName()) && p.getSize() > 0)
					.toList();
		} catch (IllegalStateException e) { // @MultipartConfig の上限を超えた
			ApiJson.error(res, 413, "ファイルが大きすぎます(画像は5MB、音声は10MBまで)");
			return;
		}

		if (imageParts.size() > 4 || audioParts.size() > 2) {
			ApiJson.error(res, 400, "画像は4枚まで、音声は2つまでです");
			return;
		}

		if (body.isEmpty() && imageParts.isEmpty() && audioParts.isEmpty()) {
			ApiJson.error(res, 400, "本文・画像・音声のどれかを入れてください");
			return;
		}

		// ここで、アカウントの種類(見ざる・言わざる・聞かざる)による投稿の制限をかける(未確定)

		try {
	        doPostMain(req, res);
	    } catch (Throwable t) {
	        log("★doPostで例外", t);
	        if (!res.isCommitted()) {
	            ApiJson.error(res, 500, t.toString());
	        }
	    }
	}
	protected void doPostMain(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
	    req.setCharacterEncoding("UTF-8");
	    Integer userId = (Integer) req.getAttribute("apiUserId");

	    String pathInfo = req.getPathInfo();
	    Integer editId = null;
	    if (pathInfo != null && pathInfo.length() > 1) {
	        try {
	            editId = Integer.parseInt(pathInfo.substring(1));
	        } catch (NumberFormatException e) {
	            ApiJson.error(res, 400, "無効な投稿IDです");
	            return;
	        }
	    }
	    String ct = req.getContentType();
	    boolean multipart = ct != null && ct.startsWith("multipart/");
	    if (editId == null && !multipart) {
	        ApiJson.error(res, 400, "multipart/form-data で送ってください");
	        return;
	    }
	    if (editId != null && req.getParameter("body") == null) {
	        ApiJson.error(res, 400, "本文が送られていません");
	        return;
	    }
		
		if (ct == null || !ct.startsWith("multipart/")) {
			ApiJson.error(res, 400, "multipart/form-data で送ってください");
			return;
		}
		String body = trim(req.getParameter("body"));
		String visibility = trim(req.getParameter("visibility"));
		if (visibility.isEmpty()) visibility = "public";
		if (!VISIBILITIES.contains(visibility)) {
			ApiJson.error(res, 400, "公開範囲が正しくありません");
			return;
		}
		if (body.codePointCount(0, body.length()) > MAX_BODY) {
			ApiJson.error(res, 400, "本文は" + MAX_BODY + "文字までです");
			return;
		}

		List<Part> imageParts;
	    List<Part> audioParts;
		try {
			imageParts = req.getParts().stream()
	                .filter(p -> "images".equals(p.getName()) && p.getSize() > 0)
	                .toList();
	        audioParts = req.getParts().stream()
	                .filter(p -> "audios".equals(p.getName()) && p.getSize() > 0)
	                .toList();
		} catch (IllegalStateException e) { // @MultipartConfig の上限を超えた
			ApiJson.error(res, 413, "ファイルが大きすぎます(画像は5MB、音声は20MBまで)");
			return;
		}

		List<PostDao.MediaRow> kept = new ArrayList<>();
		List<PostDao.MediaRow> removed = new ArrayList<>();
		if (editId != null) {
		    List<String> ids = List.of(trim(req.getParameter("removeMediaIds")).split(","));
		    try {
		        for (PostDao.MediaRow m : PostDao.mediaOf(editId)) {
		            (ids.contains(String.valueOf(m.id())) ? removed : kept).add(m);
		        }
		    } catch (SQLException e) {
		        throw new ServletException(e);
		    }
		}
		long images = imageParts.size() + kept.stream().filter(m -> "image".equals(m.type())).count();
		long audios = audioParts.size() + kept.stream().filter(m -> "audio".equals(m.type())).count();
		if (images > 4 || audios > 2) {
		    ApiJson.error(res, 400, "画像は4枚まで、音声は2つまでです");
		    return;
		}
		if (body.isEmpty() && images == 0 && audios == 0) {
		    ApiJson.error(res, 400, "本文・画像・音声のどれかを入れてください");
		    return;
		}

		// ここで、アカウントの種類(見ざる・言わざる・聞かざる)による投稿の制限をかける(未確定)

		// ============================================================
		// ① 確認(ここでは、まだ何も保存しない)
		//   画像は、ファイルの中身で形式を判定する。音声は、拡張子とサイズで確認する。
		//   問題があれば、400で返して、ここで止める
		// ============================================================
		List<byte[]> imageDatas = new ArrayList<>();
		List<String> imageExts = new ArrayList<>();
		List<String> audioExts = new ArrayList<>();
		try {
			for (Part p : imageParts) {
				// 読み込む前に、大きすぎるものを止める(メモリを使いすぎないため)
				if (p.getSize() > MAX_IMAGE) throw new IllegalArgumentException("画像は1枚5MBまでです");
				byte[] data = p.getInputStream().readAllBytes();
				if (data.length > MAX_IMAGE) throw new IllegalArgumentException("画像は1枚5MBまでです");
				String ext = imageExtension(data);
				if (ext == null) throw new IllegalArgumentException("画像は jpg / png / gif のみ使えます");
				imageDatas.add(data);
				imageExts.add(ext);
			}
			for (Part p : audioParts) {
				String name = p.getSubmittedFileName();
				int dot = name == null ? -1 : name.lastIndexOf('.');
				String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
				if (!AUDIO_EXT.contains(ext)) throw new IllegalArgumentException("音声は wav / mp3 / m4a / aac / ogg のみ使えます");
				if (p.getSize() > MAX_AUDIO) throw new IllegalArgumentException("音声は1つ10MBまでです");
				audioExts.add(ext);
			}
		} catch (IllegalArgumentException e) {
			ApiJson.error(res, 400, e.getMessage());
			return;
		}

		// ============================================================
		// ② 保存してから、③ DBに登録する
		//   途中で失敗したら、書いたファイルを消して、ゴミを残さない
		// ============================================================
		List<Path> saved = new ArrayList<>();
		List<PostDao.NewMedia> media = new ArrayList<>();
		List<List<String>> autoKeywordsList = new ArrayList<>();
		try {
			// 画像:uploadDir/images/ に、UUID の名前で保存する(元のファイル名は使わない)
			Path imageDir = config.uploadDir.resolve("images");
			for (int i = 0; i < imageDatas.size(); i++) {
				byte[] data = imageDatas.get(i);
				String fileName = java.util.UUID.randomUUID() + "." + imageExts.get(i);
				Files.createDirectories(imageDir);
				Path file = imageDir.resolve(fileName);
				Files.write(file, data);
				saved.add(file);
				BufferedImage img = ImageIO.read(new ByteArrayInputStream(data));
				Long hash = img == null ? null : ImageHash.dHash(img);
				media.add(new PostDao.NewMedia("image", fileName, hash, null));
				// ★ 自動タグ付け
				List<String> matched = new ArrayList<>();
		        if (hash != null) {
		            for (Candidate c : candidates) {
		                int distance = Long.bitCount(hash ^ c.dhash);
		                if (distance <= 12) {  // 閾値
		                    System.out.println("[AutoTag] 類似検出: " + c.keyword + " (distance=" + distance + ")");
		                    matched.add(c.keyword);
		                }
		            }
		        }
		        autoKeywordsList.add(matched);
		    }

			// 音声:uploadDir/audio/ に、UUID の名前で保存する
			Path audioDir = config.uploadDir.resolve("audio");
			for (int i = 0; i < audioParts.size(); i++) {
				String ext = audioExts.get(i);
				String fileName = UUID.randomUUID() + "." + ext;
				byte[] data;
				try (InputStream in = audioParts.get(i).getInputStream()) {
					data = in.readAllBytes();
				}
				Files.createDirectories(audioDir);
				Path file = audioDir.resolve(fileName);
				Files.write(file, data);
				saved.add(file);
				float[] v = AudioConverter.mfcc(data, ext); // WAV 以外は ffmpeg で変換して作る
				String mfcc = v == null ? null : AudioFeature.toText(v);
				media.add(new PostDao.NewMedia("audio", fileName, null, mfcc));
				
				autoKeywordsList.add(List.of());
			}

			// DBに登録(PostDao.create は、今のまま)
			int postId;
			if (editId == null) {
			    postId = PostDao.create(userId, body, visibility, media);
			} else {
			    postId = editId;
			    List<Integer> removeIds = removed.stream().map(PostDao.MediaRow::id).toList();
			    if (!PostDao.update(postId, userId, body, visibility, removeIds, media)) {
			        deleteAll(saved);
			        ApiJson.error(res, 403, "編集できません(権限がないか存在しません)");
			        return;
			    }
			    for (PostDao.MediaRow m : removed) {
			        deleteAll(List.of(uploadRoot.resolve("image".equals(m.type()) ? "images" : "audio").resolve(m.fileName())));
			    }
			}

			// 新しく追加したメディアは、一覧の最後に並ぶ
			List<PostDao.MediaRow> all = PostDao.mediaOf(postId);
			int offset = all.size() - autoKeywordsList.size();
			for (int i = 0; i < autoKeywordsList.size(); i++) {
			    for (String kw : autoKeywordsList.get(i)) {
			        PostDao.addAutoTag(all.get(offset + i).id(), kw);
			    }
			}

			ApiJson.write(res, editId == null ? 201 : 200, "{\"id\":" + postId + "}");

		} catch (SQLException e) {
			for (Path f : saved) Files.deleteIfExists(f);
			throw new ServletException(e); // doPost は SQLException を投げられないので、包む
		} catch (IOException | RuntimeException e) {
			for (Path f : saved) Files.deleteIfExists(f);
			throw e;
		}
	}                                       
		

	@Override
	protected void doDelete(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
	    req.setCharacterEncoding("UTF-8");
	    Integer userId = (Integer) req.getAttribute("apiUserId");
	    if (userId == null) {
	        ApiJson.error(res, 401, "ログインが必要です");
	        return;
	    }

	    String idStr = req.getPathInfo() == null ? null : req.getPathInfo().substring(1);
	    if (idStr == null || idStr.isBlank()) {
	        ApiJson.error(res, 400, "投稿IDを指定してください");
	        return;
	    }

	    int postId;
	    try {
	        postId = Integer.parseInt(idStr);
	    } catch (NumberFormatException e) {
	        ApiJson.error(res, 400, "無効な投稿IDです");
	        return;
	    }

	    try {
	    	List<PostDao.MediaRow> files = PostDao.mediaOf(postId); // ① 先に控える
	    	if (!PostDao.delete(postId, userId)) {                  // ② 持ち主でなければ false
	    		ApiJson.error(res, 403, "削除できません(権限がないか存在しません)");
	    		return;
	    	}
	    	for (PostDao.MediaRow f : files) {                      // ③ 消せたら、ファイルを消す
	    		Path file = uploadRoot.resolve("image".equals(f.type()) ? "images" : "audio").resolve(f.fileName());
	    		try {
	    			Files.deleteIfExists(file);
	    		} catch (IOException e) {
	    			getServletContext().log("ファイルを消せませんでした: " + file, e);
	    		}
	    	}
	    	ApiJson.write(res, 200, "{\"ok\":true}");
	    } catch (SQLException e) {
	    	throw new ServletException(e);
	    }
	}
	
	



	private Path newFile(String folder, String ext) throws IOException { // static を外す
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

	private static String extensionOf(String name) {
		if (name == null) return "";
		int i = name.lastIndexOf('.');
		return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
	}

	private static void deleteAll(List<Path> files) {
		for (Path p : files) {
			try {
				Files.deleteIfExists(p);
			} catch (IOException ignored) {
				// 消せなくても、投稿の結果には影響しない
			}
		}
	}
	
	private static int intParam(String s, int def) {
		try {
			return s == null ? def : Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return def;
		}
	}

	private static String trim(String s) {
		return s == null ? "" : s.trim();
	}
}