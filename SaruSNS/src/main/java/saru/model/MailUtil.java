package saru.model;

import java.util.Properties;

import jakarta.mail.Authenticator;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

public class MailUtil {

	// SMTPサーバー(ここはメールアドレスではなく、サーバー名を入れる)
	private static final String HOST = "smtp.gmail.com";
	private static final String PORT = "465";

	// 環境変数 → なければ VM引数(-DMAIL_USER=...)の順で読む
	private static String read(String name) {
		String v = System.getenv(name);
		if (v == null || v.isBlank()) {
			v = System.getProperty(name);
		}
		return v;
	}

	public static void send(String to, String subject, String body)
			throws MessagingException {

		final String user = read("MAIL_USER");
		final String rawPass = read("MAIL_PASS");
		// アプリパスワードは小文字の英字16文字だけ。それ以外(空白、全角空白、見えない文字)をすべて捨てる
		final String pass = rawPass == null ? null : rawPass.replaceAll("[^a-z]", "");
		System.out.println("MAIL_USER=" + user + " / len=" + (pass == null ? -1 : pass.length()));
		if (user == null || pass == null) {
			throw new MessagingException("MAIL_USER / MAIL_PASS が設定されていません");
		}
		System.out.println("MAIL_USER=" + user + " / MAIL_PASS length=" + pass.length());
		Properties props = new Properties();
		props.put("mail.smtp.host", HOST);
		props.put("mail.smtp.port", PORT);
		props.put("mail.smtp.auth", "true");
		props.put("mail.smtp.ssl.enable", "true");   // 465番は最初から暗号化
		Session session = Session.getInstance(props, new Authenticator() {
			@Override
			protected PasswordAuthentication getPasswordAuthentication() {
				return new PasswordAuthentication(user, pass);
			}
		});

		MimeMessage msg = new MimeMessage(session);
		try {
			msg.setFrom(new InternetAddress(user, "さんさるトーク", "UTF-8"));
		} catch (java.io.UnsupportedEncodingException e) {
			throw new MessagingException("送信者名の設定に失敗しました", e);
		}
		msg.setRecipients(Message.RecipientType.TO, InternetAddress.parse(to));
		msg.setSubject(subject, "UTF-8");
		msg.setText(body, "UTF-8");

		Transport.send(msg);
	}
}