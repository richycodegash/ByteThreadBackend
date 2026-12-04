package com.jamboSwift.ByteThread.Services;

import com.jamboSwift.ByteThread.DTO.*;
import com.jamboSwift.ByteThread.Enums.*;
import com.jamboSwift.ByteThread.Exceptions.ClientNotFoundException;
import com.jamboSwift.ByteThread.Exceptions.InvalidCredantials;
import com.jamboSwift.ByteThread.Exceptions.UnfoundCategory;
import com.jamboSwift.ByteThread.Models.*;
import com.jamboSwift.ByteThread.Repo.*;
import com.jamboSwift.ByteThread.Utilities.HelperClass;
import com.jamboSwift.ByteThread.Utilities.PostCreatedEvent;
import lombok.AllArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;
import java.util.stream.Collectors;

@Service
@AllArgsConstructor
public class PostService {
    private final ClientRepo clientRepo;
    private final PostRepo postRepo;
    private final CategoryRepo categoryRepo;
    private final TagsRepo tagsRepo;
    private final HelperClass helperClass;
    private final RandomGeneratorHelper randomGeneratorHelper;
    private final AccountRepo accountRepo;
    private final CloudinaryService cloudinaryService;
    private final CommentRepo commentRepo;
    private final LikeRepo likeRepo;
    private final FollowRepo followRepo;
    //private final NotificationRepo notificationRepo;
    //private  final NotificationService notificationService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public PostResponce postThemShit(PostRequest request, MultipartFile file){
        System.out.println("\n**inside post service***\n");
        String normalizedEmail = request.email().trim().toLowerCase();
        String excerpt=request.excerpt();
        Set<String> tags=request.tags();
        Set<String> categories=request.categories();
        String title=request.title().trim().toLowerCase().replace("."," ");
        String theSlug=title.trim().toLowerCase().replace(" ","-");

        System.out.println("\nFetching the client");
        Client client=clientRepo.findByEmail(normalizedEmail).orElseThrow(
                ()->new ClientNotFoundException("Account does not exist")
        );

        System.out.println("\nFetching the account");
        Account account=client.getAccount();

        if (!Objects.equals(account.getAccountName(), request.accountName())){
            throw new InvalidCredantials("Invalid account");
        }

        if (excerpt == null || excerpt.isEmpty()){
            excerpt="JamboSwift";
        }

        /*
            this block here checks for categories
         */
        Set<Category> foundCategories=new HashSet<>();
        for (String name:categories){
            System.out.println("\n***in category loop");
            String slug=helperClass.slugify(name);
            Category category1=categoryRepo.findBySlug(slug).orElseThrow(
                    ()->new UnfoundCategory("No such category found [ "+name+" ].Please chose another relevant category.")
            );
            foundCategories.add(category1);
        }

        /*
            this block here checks and adds new tags to foundTag set and the database (if not found)
         */
        Set<Tag> foundTags=new HashSet<>();
        for (String name:tags){
            System.out.println("\n***in tags loop");
            String perfectName=name.trim().toLowerCase();
            String slug=helperClass.slugify(perfectName);
            Tag tag=tagsRepo.findBySlug(slug).orElseGet(
                    ()->tagsRepo.save(
                            Tag.builder()
                                    .name(perfectName)
                                    .slug(slug)
                                    .build()
                    )
            );
            foundTags.add(tag);
        }

        if (postRepo.existsBySlug(theSlug)){
            theSlug= randomGeneratorHelper.generateRandomSlug(theSlug);
        }

        String imageUrl;
        if (file == null || file.isEmpty()) {
            // Handle the case where NO image was sent
            System.out.println("No image uploaded!");
            imageUrl="null";
        } else {
            // Handle the case where an image IS present
            Map<String, String> uploadResponse = cloudinaryService.uploadFile(file, "bytethread_uploads");

            imageUrl = uploadResponse.get("secure_url");
        }


        Post post=Post.builder()
                .title(title)
                .slug(theSlug)
                .account(account)
                .excerpt(excerpt)
                .content(request.content())
                .categories(foundCategories)
                .tags(foundTags)
                .imageUrl(imageUrl)
                .build();

        Post savedPost=postRepo.save(post);

        /*
        this was the initial thought....but it cost N+1 query problem
        Optional<List<Follow>> allAccountsFollowingMe=followRepo.findByFollowedAccount(account);

        allAccountsFollowingMe.get().forEach(
                follow -> {
                    Account followingAccount=follow.getFollowingAccount();
                    Account followedAccount=follow.getFollowedAccount();
                    System.out.println("\n***account name is : "+account.getAccountName()+",followed account name is "+followedAccount.getAccountName());
                    if (account.equals(follow.getFollowedAccount())){
                        Notification notification =Notification.builder()
                                .account(followingAccount)
                                .actor(account)
                                .message(client.getFirstName()+" "+client.getSecondName()+"("+account.getAccountName()+")"+" have posted a new thread.click to view.")
                                .post(savedPost)
                                .subject(NotificationSubject.NEW_POST)
                                .status(NotificationStatus.UNREAD)
                                .build();

                        notificationRepo.save(notification);
                    }
                }
        );*/

        // Trigger notifications asynchronously (runs in the background, doesn't block response)
        //notificationService.sendNewPostNotifications(account, client, savedPost);

        // 🚀 Publish the event here. This triggers ONLY after the transaction commits successfully.
        eventPublisher.publishEvent(new PostCreatedEvent(savedPost, client, account));

        return PostResponce.fromSlug(theSlug);
    }

    public Slice<PostListsResponce> getPost(String accountName, String category,
                                            String keyword, Pageable pageable){

        /*if (!accountRepo.existsByAccountName(userName)){
            System.out.println("\n**** client does not exist ****\n");
            throw new ClientNotFoundException("client conflict.");
        }*/
        String userName=accountName.trim().toLowerCase();

        Account account=accountRepo.findByAccountName(userName).orElseThrow(
                ()-> new ClientNotFoundException("client conflict.")
        );

        String cleanCategory = (category == null || category.isBlank()) ? null : category.trim();
        String pattern = (keyword == null || keyword.isBlank())
                ? "%"
                : "%" + keyword.trim().toLowerCase() + "%";


        Slice<Post> posts=postRepo.findPost(cleanCategory,pattern,pageable);

        List<UUID> postIds = posts.getContent().stream()
                .map(Post::getId)
                .toList();

        // 3. Fetch all post IDs that THIS user has liked in ONE single query
        Set<UUID> likedPostIds = new HashSet<>();
        if (account != null && !postIds.isEmpty()) {
            List<UUID> likedIds = likeRepo.findLikedPostIdsByAccountAndPostIds(account, postIds);
            likedPostIds.addAll(likedIds);
        }

        /*// 2. Fetch all comment counts for these posts in a SINGLE database query
        Map<UUID, Long> commentCountMap = commentRepo.countCommentsByPostIds(postIds, CommentType.PARENT_COMMENT)
                .stream()
                .collect(Collectors.toMap(
                        row -> (UUID) row[0],
                        row -> (Long) row[1]
                ));*/

        // 3. Map posts to DTOs, safely pulling the count from the map (defaulting to 0 if none)
        return posts.map(post -> {
            //long count = commentCountMap.getOrDefault(post.getId(), 0L);
            //post.setCommentsCount(count);
            //postRepo.save(post);
            boolean hasLiked = likedPostIds.contains(post.getId());
            Long followers=post.getAccount().getFollowersCountCount();
            boolean isFollowing=false;
            Account followedAccount=post.getAccount();
            if (followRepo.existsByFollowedAccountAndFollowingAccountAndStatus(followedAccount,account, FollowStatus.FOLLOWING)){
                isFollowing=true;
            }

            return PostListsResponce.fromPost(post, post.getCommentsCount(), post.getLikesCount(), hasLiked,followers,isFollowing);
        });

        //return posts.map(PostListsResponce::fromPost);
    }

    public Page<PostListsResponce> getPostWithSlug(String accountName,String postTitle,Pageable pageable){
        /*if (!accountRepo.existsByAccountName(accountName)){
            throw new ClientNotFoundException("client conflict.");
        }*/

        String userName=accountName.trim().toLowerCase();

        Account account=accountRepo.findByAccountName(userName).orElseThrow(
                ()-> new ClientNotFoundException("client conflict.")
        );

        String slug=postTitle.trim().toLowerCase();

        Page<Post> post=postRepo.findByTitleContainingIgnoreCase(slug,pageable);

        List<UUID> postIds = post.getContent().stream()
                .map(Post::getId)
                .toList();

        // 3. Fetch all post IDs that THIS user has liked in ONE single query
        Set<UUID> likedPostIds = new HashSet<>();
        if (account != null && !postIds.isEmpty()) {
            List<UUID> likedIds = likeRepo.findLikedPostIdsByAccountAndPostIds(account, postIds);
            likedPostIds.addAll(likedIds);
        }

        /*// 2. Fetch all comment counts for these posts in a SINGLE database query
        Map<UUID, Long> commentCountMap = commentRepo.countCommentsByPostIds(postIds, CommentType.PARENT_COMMENT)
                .stream()
                .collect(Collectors.toMap(
                        row -> (UUID) row[0],
                        row -> (Long) row[1]
                ));*/


        // 3. Map posts to DTOs, safely pulling the count from the map (defaulting to 0 if none)
        return post.map(thePost -> {
            //long count = commentCountMap.getOrDefault(thePost.getId(), 0L);
            boolean hasLiked = likedPostIds.contains(thePost.getId());
            Long followers=thePost.getAccount().getFollowersCountCount();
            boolean isFollowing=false;
            Account followedAccount=thePost.getAccount();
            if (followRepo.existsByFollowedAccountAndFollowingAccountAndStatus(followedAccount,account, FollowStatus.FOLLOWING)){
                isFollowing=true;
            }
            return PostListsResponce.fromPost(thePost, thePost.getCommentsCount(), thePost.getLikesCount(), hasLiked,followers,isFollowing);
        });

    }

    public Page<PostListsResponce> getPostByUser(String accountName,Pageable pageable){
      /*  if (!accountRepo.existsByAccountName(accountName)){
            throw new ClientNotFoundException("client conflict.");
        }*/

        String userName=accountName.trim();
        System.out.println("\n**** user name in the service "+userName);

        Account account=accountRepo.findByAccountName(userName).orElseThrow(
                ()-> new ClientNotFoundException("client conflict.")
        );

        String accName=accountName.trim();

        Page<Post> posts=postRepo.findByAccount(accName, pageable);

       /* List<UUID> postIds = posts.getContent().stream()
                .map(Post::getId)
                .toList();

        // 2. Fetch all comment counts for these posts in a SINGLE database query
        Map<UUID, Long> commentCountMap = commentRepo.countCommentsByPostIds(postIds, CommentType.PARENT_COMMENT)
                .stream()
                .collect(Collectors.toMap(
                        row -> (UUID) row[0],
                        row -> (Long) row[1]
                ));*/

        List<UUID> postIds = posts.getContent().stream()
                .map(Post::getId)
                .toList();

        // 3. Fetch all post IDs that THIS user has liked in ONE single query
        Set<UUID> likedPostIds = new HashSet<>();
        if (account != null && !postIds.isEmpty()) {
            List<UUID> likedIds = likeRepo.findLikedPostIdsByAccountAndPostIds(account, postIds);
            likedPostIds.addAll(likedIds);
        }


        // 3. Map posts to DTOs, safely pulling the count from the map (defaulting to 0 if none)
        return posts.map(thePost -> {
            //long count = commentCountMap.getOrDefault(thePost.getId(), 0L);
            boolean hasLiked = likedPostIds.contains(thePost.getId());
            Long followers=thePost.getAccount().getFollowersCountCount();
            boolean isFollowing=false;
            Account followedAccount=thePost.getAccount();
            if (followRepo.existsByFollowedAccountAndFollowingAccountAndStatus(followedAccount,account, FollowStatus.FOLLOWING)){
                isFollowing=true;
            }
            return PostListsResponce.fromPost(thePost, thePost.getCommentsCount(), thePost.getLikesCount(),hasLiked,followers,isFollowing );
        });

    }

    public PostListsResponce udpadePost(UpdatePostRequest request){
        String email=request.email().trim().toLowerCase();
        String accountName=request.accountName().trim().toLowerCase();
        UUID id=request.postId();
        String content= (request.content().isPresent()&& !request.content().get().isEmpty()) ? request.content().get().trim() : "null";
        String excerpt=(request.excerpt().isPresent() && !request.excerpt().get().isEmpty()) ? request.excerpt().get().trim() : "null";

        Client client=clientRepo.findByEmail(email).orElseThrow(
                ()->new InvalidCredantials("Invalid credentials.")
        );

        Account account=client.getAccount();

        if (!Objects.equals(account.getAccountName(), accountName)){
            throw new InvalidCredantials("Invalid credentials.You are not the owner of this post.");
        }

        Post post=postRepo.findById(id).orElseThrow(
                ()->new ClientNotFoundException("Invalid post.")
        );

        if (post.getAccount().getId()!=account.getId()){
            throw new InvalidCredantials("This post does not belong to your account.");
        }

        if (!content.equals("null")){
            post.setContent(content);
        }

        if (!excerpt.equals("null")){
            post.setExcerpt(excerpt);
        }

        postRepo.save(post);

        Long commentCount=commentRepo.countByPostId(post.getId());
        boolean hadLiked=likeRepo.existsByAccountAndPost(account,post);
        Long followers=post.getAccount().getFollowersCountCount();

        boolean isFollowing=false;
        Account followedAccount=post.getAccount();
        if (followRepo.existsByFollowedAccountAndFollowingAccountAndStatus(followedAccount,account, FollowStatus.FOLLOWING)){
            isFollowing=true;
        }

        return PostListsResponce.fromPost(post,commentCount, post.getLikesCount(),hadLiked,followers,isFollowing);
    }

    public void deletePost(DeletePostRequest request){
        String email=request.email().trim().toLowerCase();
        UUID id=request.postId();
        String accountName=request.accountName().trim().toLowerCase();

        Client client=clientRepo.findByEmail(email).orElseThrow(
                ()->new InvalidCredantials("Invalid credentials.")
        );

        Account account=client.getAccount();

        if (!Objects.equals(account.getAccountName(), accountName)){
            throw new InvalidCredantials("Invalid credentials.You are not the owner of this post.");
        }

        Post post=postRepo.findById(id).orElseThrow(
                ()->new ClientNotFoundException("Post not found.")
        );

        if (post.getAccount().getId()!=account.getId()){
            throw new InvalidCredantials("This post does not belong to your account.");
        }

        postRepo.delete(post);


    }

    public Page<PostListsResponce> getPostByTag(String tagSlug,String accountName,Pageable pageable){
        /*if (!accountRepo.existsByAccountName(accountName)){
            throw new ClientNotFoundException("client conflict.");
        }*/

        String userName=accountName.trim().toLowerCase();

        Account account=accountRepo.findByAccountName(userName).orElseThrow(
                ()-> new ClientNotFoundException("client conflict.")
        );

        Tag tag=tagsRepo.findBySlug(tagSlug).orElseThrow(
                ()->new ClientNotFoundException("Tag does not exist.")
        );

        Page<Post> posts=postRepo.findByTags_Slug(tag.getSlug(),pageable);

        /*List<UUID> postIds = posts.getContent().stream()
                .map(Post::getId)
                .toList();

        // 2. Fetch all comment counts for these posts in a SINGLE database query
        Map<UUID, Long> commentCountMap = commentRepo.countCommentsByPostIds(postIds, CommentType.PARENT_COMMENT)
                .stream()
                .collect(Collectors.toMap(
                        row -> (UUID) row[0],
                        row -> (Long) row[1]
                ));*/


        // 3. Map posts to DTOs, safely pulling the count from the map (defaulting to 0 if none)
        return posts.map(thePost -> {
            //long count = commentCountMap.getOrDefault(thePost.getId(), 0L);
            boolean hadLiked=likeRepo.existsByAccountAndPost(account,thePost);
            Long followers=thePost.getAccount().getFollowersCountCount();
            boolean isFollowing=false;
            Account followedAccount=thePost.getAccount();
            if (followRepo.existsByFollowedAccountAndFollowingAccountAndStatus(followedAccount,account, FollowStatus.FOLLOWING)){
                isFollowing=true;
            }

            return PostListsResponce.fromPost(thePost, thePost.getCommentsCount(), thePost.getLikesCount(), hadLiked,followers,isFollowing);
        });
    }

    public PostListsResponce getPostById(UUID postId,String accountName){
        String userName=accountName.trim().toLowerCase();

        Account account=accountRepo.findByAccountName(userName).orElseThrow(
                ()-> new ClientNotFoundException("client conflict.")
        );

        Post thePost=postRepo.getReferenceById(postId);

        boolean hadLiked=likeRepo.existsByAccountAndPost(account,thePost);
        Long followers=thePost.getAccount().getFollowersCountCount();
        boolean isFollowing=false;
        Account followedAccount=thePost.getAccount();
        if (followRepo.existsByFollowedAccountAndFollowingAccountAndStatus(followedAccount,account, FollowStatus.FOLLOWING)){
            isFollowing=true;
        }

        return PostListsResponce.fromPost(thePost, thePost.getCommentsCount(), thePost.getLikesCount(), hadLiked,followers,isFollowing);


    }

}
