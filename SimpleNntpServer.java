import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.sql.*;
import java.util.*;

public class SimpleNntpServer {
    private static final String DB_URL = "jdbc:mysql://localhost:3306/usenet?useSSL=false&serverTimezone=UTC";
    private static final String DB_USER = "root";
    private static final String DB_PASS = "your_password"; // Set your MySQL root password

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
        server.createContext("/", new IndexHandler());
        server.createContext("/api/list", new ListHandler());
        server.createContext("/api/articles", new ArticleHandler());
        server.createContext("/api/search", new SearchHandler());
        server.setExecutor(null);
        server.start();
        System.out.println("Server started at http://localhost:8080");
    }

    static class IndexHandler implements HttpHandler {
        public void handle(HttpExchange e) throws IOException {
            String html = "<!DOCTYPE html><html><head><meta charset='UTF-8'><title>Usenet NNTP Client</title>" +
              "<style>body{font-family:Arial;padding:40px;background:#eee}h1{color:#333;text-align:center;}" +
              ".container{max-width:900px;margin:0 auto;background:white;padding:30px;border-radius:10px;box-shadow:0 2px 8px rgba(0,0,0,0.08);}" +
              ".group-list ul{list-style:none;padding:0;} .group-list li{padding:10px;margin:5px 0;background:#fafafa;border-radius:5px;cursor:pointer;}" +
              ".fav{color:#FFD700;} .article-box{margin:30px 0;padding:20px;background:#f1f1f1;border-radius:10px;}" +
              ".search{margin:20px 0;text-align:center;}" +
              "</style></head><body>" +
              "<div class='container'><h1>Usenet NNTP Client</h1>" +
              "<div class='search'><input id='searchBox' placeholder='Search newsgroups...' style='padding:8px;font-size:18px;width:50%;border-radius:5px;border:1px solid #aaa;'> <button onclick='searchGroups()'>Search</button></div>" +
              "<div class='group-list'><h2>Newsgroups</h2><ul id='groups'></ul></div>" +
              "<div id='article'></div>" +
              "<script>" +
              "function loadGroups(){ fetch('/api/list').then(r=>r.json()).then(gs=>{ var ul=document.getElementById('groups');ul.innerHTML=''; gs.forEach(g=>{ var li=document.createElement('li');li.textContent=g;li.onclick=function(){loadArticles(g)}; ul.appendChild(li); }); }); }" +
              "function searchGroups(){ var q=document.getElementById('searchBox').value; fetch('/api/search?q='+encodeURIComponent(q)).then(r=>r.json()).then(gs=>{ var ul=document.getElementById('groups');ul.innerHTML=''; gs.forEach(g=>{ var li=document.createElement('li');li.textContent=g;li.onclick=function(){loadArticles(g)}; ul.appendChild(li); }); }); }" +
              "function loadArticles(g){ fetch('/api/articles?group='+encodeURIComponent(g)).then(r=>r.json()).then(as=>{ var ad=document.getElementById('article');if(as.length===0){ad.innerHTML='<div class=article-box>No articles cached yet.</div>';}else{ var h='<div class=article-box><h3>'+g+'</h3><ul>';as.forEach(a=>{h+='<li><b>'+a.subject+'</b>: '+a.body+'</li>';}); h+='</ul></div>';ad.innerHTML=h;} }); }" +
              "window.onload=loadGroups;" +
              "</script></div></body></html>";
            e.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            e.sendResponseHeaders(200, html.getBytes("UTF-8").length);
            e.getResponseBody().write(html.getBytes("UTF-8"));
            e.getResponseBody().close();
        }
    }

    static class ListHandler implements HttpHandler {
        public void handle(HttpExchange e) throws IOException {
            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
                 Statement s = conn.createStatement()) {
                ResultSet rs = s.executeQuery("SELECT group_name FROM newsgroups ORDER BY group_name");
                List<String> gs = new ArrayList<>();
                while (rs.next()) { gs.add(rs.getString(1)); }
                String out="["+String.join(",",gs.stream().map(g->"\""+g+"\"").toArray(String[]::new))+"]";
                e.getResponseHeaders().set("Content-Type", "application/json");
                e.sendResponseHeaders(200, out.length());
                e.getResponseBody().write(out.getBytes());
                e.getResponseBody().close();
            } catch (Exception ex) { e.sendResponseHeaders(500, 0); e.getResponseBody().close(); }
        }
    }

    static class ArticleHandler implements HttpHandler {
        public void handle(HttpExchange e) throws IOException {
            String group = "";
            String query = e.getRequestURI().getQuery();
            if (query != null && query.startsWith("group=")) {
                group = query.substring(6).replace("+", " ").replace("%20", " ");
            }
            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
                 PreparedStatement ps = conn.prepareStatement("SELECT subject,body FROM articles WHERE group_name=? ORDER BY id DESC LIMIT 10")) {
                ps.setString(1, group);
                ResultSet rs = ps.executeQuery();
                List<String> as = new ArrayList<>();
                while (rs.next()) {
                    String subj=rs.getString("subject"),body=rs.getString("body");
                    as.add("{\"subject\":\""+subj+"\",\"body\":\""+body+"\"}");
                }
                String out = "["+String.join(",",as)+"]";
                e.getResponseHeaders().set("Content-Type", "application/json");
                e.sendResponseHeaders(200,out.length());
                e.getResponseBody().write(out.getBytes());
                e.getResponseBody().close();
            } catch (Exception ex) { e.sendResponseHeaders(500, 0); e.getResponseBody().close(); }
        }
    }

    static class SearchHandler implements HttpHandler {
        public void handle(HttpExchange e) throws IOException {
            String q = "";
            String query = e.getRequestURI().getQuery();
            if (query != null && query.startsWith("q=")) {
                q = query.substring(2).replace("+", " ").replace("%20"," ");
            }
            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
                PreparedStatement ps = conn.prepareStatement("SELECT group_name FROM newsgroups WHERE group_name LIKE ? ORDER BY group_name")) {
                ps.setString(1, "%" + q + "%");
                ResultSet rs = ps.executeQuery();
                List<String> gs = new ArrayList<>();
                while (rs.next()) { gs.add(rs.getString(1)); }
                String out="["+String.join(",",gs.stream().map(g->"\""+g+"\"").toArray(String[]::new))+"]";
                e.getResponseHeaders().set("Content-Type", "application/json");
                e.sendResponseHeaders(200, out.length());
                e.getResponseBody().write(out.getBytes());
                e.getResponseBody().close();
            } catch (Exception ex) { e.sendResponseHeaders(500, 0); e.getResponseBody().close(); }
        }
    }
}
