package com.moviematch.moviematch.moviecontrollers;


import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;


import com.moviematch.moviematch.controllers.CurrentUserAdvice;
import com.moviematch.moviematch.models.users;
import com.moviematch.moviematch.moviemodels.GENRE;
import com.moviematch.moviematch.moviemodels.MovieInformation;
import com.moviematch.moviematch.moviemodels.MovieRepository;
import com.moviematch.moviematch.sessionmodels.SessionRepository;
import com.moviematch.moviematch.sessionmodels.SessionInformation;
import com.moviematch.moviematch.moviemodels.MovieVoteRepository;
import com.moviematch.moviematch.moviemodels.Vote;
import com.moviematch.moviematch.moviemodels.SessionMember;
import com.moviematch.moviematch.moviemodels.SessionMemberRepository;
import com.moviematch.moviematch.models.usersrepository;
import java.util.List;
import java.util.Random;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;

import com.moviematch.moviematch.tmdb.TmdbClient;
import com.moviematch.moviematch.recommendations.MovieIdeas;
import com.moviematch.moviematch.sessioncontrollers.JoinCodes;
import org.springframework.beans.factory.annotation.Autowired;

@Controller
public class movieController {
    private final MovieRepository MovieRepository;
    private final SessionRepository SessionRepository;
    private final TmdbClient TmdbClient;
    private final MovieVoteRepository MovieVoteRepository;
    private final usersrepository UsersRepository;
    private final SessionMemberRepository SessionMemberRepository;

    public movieController(MovieRepository MovieRepository, SessionRepository SessionRepository, TmdbClient TmdbClient, MovieVoteRepository MovieVoteRepository, usersrepository UsersRepository, SessionMemberRepository SessionMemberRepository) {
        this.MovieRepository = MovieRepository;
        this.SessionRepository = SessionRepository;
        this.TmdbClient = TmdbClient;
        this.MovieVoteRepository = MovieVoteRepository;
        this.UsersRepository = UsersRepository; 
        this.SessionMemberRepository = SessionMemberRepository;
    }
   
    // "Picked for you" / "Popular right now" rows at the top of the Submit a movie page
    @Autowired
    private MovieIdeas movieIdeas;

    // join code shown on the invite page (sessioncontrollers/JoinCodes)
    @Autowired
    private JoinCodes joinCodes;

    @GetMapping("/Asessions/{Sid}/movies/new")
    public String newMovie(@PathVariable long Sid, Model model, HttpServletRequest request) {
        if (!isInvited(Sid, request)) {
            return "redirect:/dashboard";
        }
        if (isArchived(Sid, request)) {
            return "redirect:/Asessions/" + Sid + "/movies/archived";
        }
        model.addAttribute("movie", new MovieForm());
        return showCreateForm(model, Sid, request);
    }

    @GetMapping({"/Asessions/{Sid}/movies/main", "/Asessions/{Sid}/movies/main"})
    public String showMovies(@PathVariable long Sid, Model model, HttpServletRequest request) {
        if (!isInvited(Sid, request)) {
            return "redirect:/dashboard";
        }
        if (isArchived(Sid, request)) {
            return "redirect:/Asessions/" + Sid + "/movies/archived";
        }
        SessionInformation session = SessionRepository.findById(Sid).orElseThrow();
        model.addAttribute("movies", MovieRepository.findBySessionOrderByMovieVoteCountDescUidAsc(session));
        model.addAttribute("AsessionId", Sid);
        model.addAttribute("Asession", session);

        Integer voter = CurrentUserAdvice.currentUserId(request);
        Optional<Vote> existingVote = Optional.empty();
        if (voter != null) {
            existingVote = MovieVoteRepository.findBySessionIdAndUserId(Sid, voter.longValue());
        }
        model.addAttribute("hasVoted", existingVote.isPresent());
        model.addAttribute("votedMovieId", existingVote.map(Vote::getMovieId).orElse(null));
        return "movies/showall";
    }

    @PostMapping("/Asessions/{Sid}/movies/add")
    public String addMovie(@Valid @ModelAttribute("movie") MovieForm form, @PathVariable long Sid,
                            BindingResult bindingResult, Model model, HttpServletRequest request) {
        // if (form.getMovieTitle() != null && form.getMovieVoteCount() != 0) {
        //     bindingResult.rejectValue("movieTitle", "duplicate", "This movie has already been suggested");
        // }
        if (!isInvited(Sid, request)) {
            return "redirect:/dashboard";
        }
        if (isArchived(Sid, request)) {
            return "redirect:/Asessions/" + Sid + "/movies/archived";
        }
        if (bindingResult.hasErrors()) {
            return showCreateForm(model, Sid, request);
        }

        MovieInformation movie = new MovieInformation();
        form.applyTo(movie); 
        movie.setAddedByUserId(CurrentUserAdvice.currentUserId(request));

        if (form.getTmdbMovieId() != null && TmdbClient.isConfigured()) {

            try {
                Map<String, String> crew = TmdbClient.crew(form.getTmdbMovieId());
                if (isBlank(movie.getMovieDirector())) movie.setMovieDirector(crew.get("director"));
                if (isBlank(movie.getMovieWriter())) movie.setMovieWriter(crew.get("writer"));
                if (isBlank(movie.getMovieComposer())) movie.setMovieComposer(crew.get("composer"));
                if (isBlank(movie.getMovieCinematographer())) movie.setMovieCinematographer(crew.get("cinematographer"));
                movie.setMovieCast(crew.get("cast"));
            } catch (RuntimeException e) {
                System.out.println("TMDB look up failed");
            }
        }

        SessionInformation session = SessionRepository.findById(Sid).orElseThrow();
        movie.setSession(session);
        MovieRepository.save(movie);
        return "redirect:/Asessions/"+ Sid +"/movies/main";
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    
    @GetMapping("/Asessions/{Sid}/movies/{id}")
    public String showMovie(
            @PathVariable long id,
            @PathVariable long Sid,
            Model model,
            HttpServletRequest request) {

        if (!isInvited(Sid, request)) {
            return "redirect:/dashboard";
        }

        MovieInformation movie = findMovieInformation(id);

        if (movie.getSession() == null ||
                movie.getSession().getUid() != Sid) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Movie not in this session");
        }

        SessionInformation session =
                SessionRepository.findById(Sid).orElseThrow();

        model.addAttribute("movie", movie);
        model.addAttribute("AsessionId", Sid);
        model.addAttribute("Asession", session);

        return "movies/details";
    }



    @GetMapping("/Asessions/{Sid}/movies/{id}/edit")
    public String editMovie(@PathVariable long id, @PathVariable long Sid, Model model,
                            HttpServletRequest request) {
        if (!isInvited(Sid, request)) {
            return "redirect:/dashboard";
        }
        if (isArchived(Sid, request)) {
            return "redirect:/Asessions/" + Sid + "/movies/archived";
        }
        MovieInformation movie = findMovieInformation(id);
        checkIsHost(movie.getSession(), request);
        model.addAttribute("movie", MovieForm.from(movie));
        model.addAttribute("movieId", id);
        model.addAttribute("AsessionId", Sid);
        model.addAttribute("genres", GENRE.values());
        return "movies/edit";
    }


    @GetMapping("/Asessions/{Sid}/movies/invite") 
    public String invite(@PathVariable long Sid, Model model, HttpServletRequest request) {
        if (!isInvited(Sid, request)) {
            return "redirect:/dashboard";
        }
        if (isArchived(Sid, request)) {
            return "redirect:/Asessions/" + Sid + "/movies/archived";
        }
        SessionInformation session = SessionRepository.findById(Sid)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Movie not found"));
        checkIsHost(session, request);

        model.addAttribute("AsessionId", Sid);
        model.addAttribute("Asession", session);
        model.addAttribute("joinCode", joinCodes.codeFor(session));
        return "movies/invite";
    }


    @PostMapping("/Asessions/{Sid}/movies/{id}/update")
    public String updateMovie(@PathVariable long id,
                              @PathVariable long Sid,
                               @Valid @ModelAttribute("movie") MovieForm form,
                               BindingResult bindingResult, Model model,
                               HttpServletRequest request) {
        if (!isInvited(Sid, request)) {
            return "redirect:/dashboard";
        }
        if (isArchived(Sid, request)) {
            return "redirect:/Asessions/" + Sid + "/movies/archived";
        }
        MovieInformation existing = findMovieInformation(id);
        checkIsHost(existing.getSession(), request);
        if (bindingResult.hasErrors()) {
            model.addAttribute("movieId", id);
             model.addAttribute("AsessionId", Sid);
            model.addAttribute("genres", GENRE.values());
            return "movies/edit";
        }


        form.applyTo(existing);
        MovieRepository.save(existing);
        return "redirect:/Asessions/"+ Sid +"/movies/" + id;
    }


    @GetMapping("/Asessions/{Sid}/movies/{id}/delete")
    public String deletePage(@PathVariable long id, @PathVariable long Sid, Model model,
                             HttpServletRequest request) {
        if (!isInvited(Sid, request)) {
            return "redirect:/dashboard";
        }
        MovieInformation movie = findMovieInformation(id);
        checkIsHost(movie.getSession(), request);
        model.addAttribute("movie", movie);
        model.addAttribute("AsessionId", Sid);
        return "movies/delete";
    }


    @PostMapping("/Asessions/{Sid}/movies/{id}/delete")
    public String deleteMovie(@PathVariable long id, @PathVariable long Sid,
                              HttpServletRequest request) {
        if (!isInvited(Sid, request)) {
            return "redirect:/dashboard";
        }
        if (isArchived(Sid, request)) {
            return "redirect:/Asessions/" + Sid + "/movies/archived";
        }
        MovieInformation movie = findMovieInformation(id);
        checkIsHost(movie.getSession(), request);
        MovieRepository.delete(movie);
        return "redirect:/Asessions/"+ Sid +"/movies/main";
    }


    private String showCreateForm(Model model, long Sid, HttpServletRequest request) {
        model.addAttribute("genres", GENRE.values());
        model.addAttribute("AsessionId", Sid);
        movieIdeas.addTo(model, CurrentUserAdvice.currentUserId(request));
        return "movies/create";
    }


    // only the session's host (or an admin) can edit/delete movies or reset votes,
    // even if someone types the URL in directly
    private void checkIsHost(SessionInformation session, HttpServletRequest request) {
        if (session != null && CurrentUserAdvice.isAdmin(request)) {
            return;
        }
        Integer userId = CurrentUserAdvice.currentUserId(request);
        if (session == null || !session.canBeManagedBy(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the host can do that");
        }
    }

    private MovieInformation findMovieInformation(long id) {
        return MovieRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Movie not found"));
    }

    @PostMapping("/Asessions/{Sid}/movies/{id}/vote")
    public String voteMovie(@PathVariable long Sid, @PathVariable long id, HttpServletRequest request) {
        if (!isInvited(Sid, request)) {
            return "redirect:/dashboard";
        }
        if (isArchived(Sid, request)) {
            return "redirect:/Asessions/" + Sid + "/movies/archived";
        }
        MovieInformation movie = findMovieInformation(id);

        Integer voter = CurrentUserAdvice.currentUserId(request);
        if (voter == null) {
            return "redirect:/login/";
        }
        if (MovieVoteRepository.findBySessionIdAndUserId(Sid, voter.longValue()).isPresent()) {
            return "redirect:/Asessions/" + Sid + "/movies/main";
        }

        MovieVoteRepository.save(new Vote(null, Sid, voter.longValue(), id));
        movie.setMovieCount(movie.getMovieVoteCount() + 1);
        MovieRepository.save(movie);
        return "redirect:/Asessions/" + Sid + "/movies/main";
    }

    @PostMapping("/Asessions/{Sid}/movies/invite")
    public String inviteUsers(@PathVariable long Sid, @RequestParam String username, HttpServletRequest request, RedirectAttributes redirectAttributes) {
        if (!isInvited(Sid, request)) {
            return "redirect:/dashboard";
        }
        if (isArchived(Sid, request)) {
            return "redirect:/Asessions/" + Sid + "/movies/archived";
        }
        SessionInformation session = SessionRepository.findById(Sid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Session not found"));
        checkIsHost(session, request);

        Optional<users> invitation = UsersRepository.findByUsername(username.trim());
        if (invitation.isEmpty()) {
            redirectAttributes.addFlashAttribute("doesNotExistError", "User '" + username + "' does not exist.");
            return "redirect:/Asessions/" + Sid + "/movies/invite";
        }

        Long invitedUserId = (long) invitation.get().getUid();
        if (SessionMemberRepository.findBySessionIdAndUserId(Sid, invitedUserId).isPresent()) {
            redirectAttributes.addFlashAttribute("InSessionError", "User '" + username + "' is already in the session.");
            return "redirect:/Asessions/" + Sid + "/movies/invite";
        }

        SessionMemberRepository.save(new SessionMember(null, Sid, invitedUserId));

        return "redirect:/Asessions/" + Sid + "/movies/main";
    }

    public boolean hostCanAccess(long Sid, HttpServletRequest request) {
        SessionInformation session = SessionRepository.findById(Sid).orElse(null);
        if (session == null) {
            return false;
        }
        if (CurrentUserAdvice.isAdmin(request)) {
            return true;
        }
        Integer user = CurrentUserAdvice.currentUserId(request);
        return session.canBeManagedBy(user);
    }

    public boolean isInvited(long Sid, HttpServletRequest request) {
        Integer user = CurrentUserAdvice.currentUserId(request);
        if (user == null) {
            return false;
        }
        if (SessionMemberRepository.findBySessionIdAndUserId(Sid, user.longValue()).isPresent()) {
            return true;
        }
        if (hostCanAccess(Sid, request)) {
            return true;
        }
        return false;
    }

    @PostMapping("/Asessions/{Sid}/movies/reset")
    public String resetVotes(@PathVariable long Sid, HttpServletRequest request) {
        if (!isInvited(Sid, request)) {
            return "redirect:/dashboard";
        }
        if (isArchived(Sid, request)) {
            return "redirect:/Asessions/" + Sid + "/movies/archived";
        }
        SessionInformation session = SessionRepository.findById(Sid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Session not found"));
        checkIsHost(session, request);
        List<MovieInformation> movies = MovieRepository.findBySession(session);
        for (MovieInformation movie : movies) {
            movie.setMovieCount(0);
        }
        List<Vote> sessionVotes = MovieVoteRepository.findBySessionId(Sid);
        MovieVoteRepository.deleteAll(sessionVotes);
        MovieRepository.saveAll(movies);
        return "redirect:/Asessions/" + Sid + "/movies/main";
    }

    @PostMapping("/Asessions/{Sid}/movies/deletevote")
    public String deleteVotes(@PathVariable long Sid, HttpServletRequest request) {
        if (!isInvited(Sid, request)) {
            return "redirect:/dashboard";
        }
        if (isArchived(Sid, request)) {
            return "redirect:/Asessions/" + Sid + "/movies/archived";
        }
        Integer voter = CurrentUserAdvice.currentUserId(request);
        Optional<Vote> existingVote = Optional.empty();
        if (voter != null) {
            existingVote = MovieVoteRepository.findBySessionIdAndUserId(Sid, voter.longValue());
        }
        if (existingVote.isPresent()) {
            Long votedMovie = existingVote.get().getMovieId();
            MovieInformation movie = findMovieInformation(votedMovie);
            movie.setMovieCount(movie.getMovieVoteCount() - 1);
            MovieVoteRepository.delete(existingVote.get());
            MovieRepository.save(movie);
        }
        return "redirect:/Asessions/" + Sid + "/movies/main";
    }

    @GetMapping("/Asessions/{Sid}/movies/archived") 
    public String closeSession(@PathVariable long Sid, HttpServletRequest request, Model model) {
        if (!isInvited(Sid, request)) {
            return "redirect:/dashboard";
        }
        SessionInformation session = SessionRepository.findById(Sid).orElseThrow();

        if (!session.getSessionEnded()) {
            return "redirect:/Asessions/" + Sid + "/movies/main"; 
        }

        MovieInformation winner = null;
        if (session.getWinningMovie() != null) {
            winner = MovieRepository.findById(session.getWinningMovie()).orElse(null);
        }

        List<Vote> votes = MovieVoteRepository.findBySessionId(Sid);
        List<String> voteBreakdown = new ArrayList<>();
        for (Vote vote : votes) {
            String voterUsername = "Unknown";
            String voterDisplayName = "Unknown";
            Optional<users> voterOpt = UsersRepository.findById(vote.getUserId().intValue());
            if (voterOpt.isPresent()) {
                voterUsername = voterOpt.get().getUsername();
                voterDisplayName = voterOpt.get().getDisplayname();
            }
            MovieInformation movie = MovieRepository.findById(vote.getMovieId()).orElse(null);
            String movieName = "Unknown Movie";
            if (movie != null) {
                movieName = movie.getMovieTitle();
            }
            voteBreakdown.add(voterDisplayName + " (@" +voterUsername+ ") voted for " + movieName + ". ");
        }

        model.addAttribute("Asession", session);
        model.addAttribute("winner", winner);
        model.addAttribute("voteBreakdown", voteBreakdown);
        return "Asessions/archived";
    }

    @PostMapping("/Asessions/{Sid}/end")
    public String endSession(@PathVariable long Sid, HttpServletRequest request, RedirectAttributes redirectAttributes) {
        if (!isInvited(Sid, request)) {
            return "redirect:/dashboard";
        }
        SessionInformation session = SessionRepository.findById(Sid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Session not found"));
        checkIsHost(session, request);

        if (session.getSessionEnded()) {
            return "redirect:/Asessions/" + Sid + "/movies/archived"; 
        }

        List<MovieInformation> movies = MovieRepository.findBySession(session);

        if (movies.size() < 1) {
            redirectAttributes.addFlashAttribute("errorMessage", "You cannot archive an empty session.");
            return "redirect:/Asessions/" + Sid;
        }

        List<MovieInformation> topMovies =  new ArrayList<>();
        int maxVotes = -1;
        Random random = new Random();
        for (MovieInformation movie : movies) {
            if (movie.getMovieVoteCount() > maxVotes) {
                maxVotes = movie.getMovieVoteCount();
                topMovies.clear();
                topMovies.add(movie);
            }
            else if (movie.getMovieVoteCount() == maxVotes) {
                topMovies.add(movie);
            }
        }
        MovieInformation winner = null;
        if (!topMovies.isEmpty()) {
            winner = topMovies.get(random.nextInt(topMovies.size()));
        }

        if (winner != null) {
            session.setWinningMovie(winner.getUid());
        }

        session.setSessionEnded(true);
        SessionRepository.save(session);
        return "redirect:/Asessions/" + Sid + "/movies/archived";
    }

    public boolean isArchived(long Sid, HttpServletRequest request) {
        SessionInformation session = SessionRepository.findById(Sid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Session not found"));
        if (session.getSessionEnded()) {
            return true;
        }
        return false;
    }
}
