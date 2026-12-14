package saru.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class Comment {
    private int id;
    private int post_id;
    private int user_id;
    private String body;
    private LocalDateTime created_at;
    private String author_user_name;
    private String author_user_mail;
    private String author_type;
    private int like_count;
    private boolean liked;
    private List<CommentMedia> media = new ArrayList<>();
    public List<CommentMedia> getMedia() { return media; }
    public void setMedia(List<CommentMedia> media) { this.media = media; }

    public Comment() {}

    public Comment(int id, int post_id, int user_id, String body, LocalDateTime created_at,
                   String author_user_name, String author_user_mail, String author_type,
                   int like_count, boolean liked) {
        this.id = id;
        this.post_id = post_id;
        this.user_id = user_id;
        this.body = body;
        this.created_at = created_at;
        this.author_user_name = author_user_name;
        this.author_user_mail = author_user_mail;
        this.author_type = author_type;
        this.like_count = like_count;
        this.liked = liked;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public int getPost_id() { return post_id; }
    public void setPost_id(int post_id) { this.post_id = post_id; }

    public int getUser_id() { return user_id; }
    public void setUser_id(int user_id) { this.user_id = user_id; }

    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }

    public LocalDateTime getCreated_at() { return created_at; }
    public void setCreated_at(LocalDateTime created_at) { this.created_at = created_at; }

    public String getAuthor_user_name() { return author_user_name; }
    public void setAuthor_user_name(String author_user_name) { this.author_user_name = author_user_name; }

    public String getAuthor_user_mail() { return author_user_mail; }
    public void setAuthor_user_mail(String author_user_mail) { this.author_user_mail = author_user_mail; }

    public String getAuthor_type() { return author_type; }
    public void setAuthor_type(String author_type) { this.author_type = author_type; }

    public int getLike_count() { return like_count; }
    public void setLike_count(int like_count) { this.like_count = like_count; }

    public boolean isLiked() { return liked; }
    public void setLiked(boolean liked) { this.liked = liked; }
}