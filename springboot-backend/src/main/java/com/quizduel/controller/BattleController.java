package com.quizduel.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.quizduel.dto.BattleDtos.BattleRow;
import com.quizduel.dto.BattleDtos.BattleSetDto;
import com.quizduel.dto.BattleDtos.GenerateRequest;
import com.quizduel.dto.BattleDtos.GenerateResult;
import com.quizduel.dto.BattleDtos.SeriesDto;
import com.quizduel.dto.BattleDtos.SubmitAnswersRequest;
import com.quizduel.dto.BattleDtos.SubmitResponse;
import com.quizduel.dto.BattleDtos.UpdateSetRequest;
import com.quizduel.security.AuthGuard;
import com.quizduel.service.BattleService;

@RestController
@RequestMapping("/api/battles")
public class BattleController {

    private static final String AUTH = "Authorization";

    private final BattleService battles;
    private final AuthGuard guard;

    public BattleController(BattleService battles, AuthGuard guard) {
        this.battles = battles;
        this.guard = guard;
    }

    // ---------- teacher ----------

    /** Today's Battles table. */
    @GetMapping("/today")
    public List<BattleRow> today(@RequestHeader(value = AUTH, required = false) String auth,
                                 @RequestParam(value = "sectionId", required = false) String sectionId) {
        return battles.today(guard.requireRole(auth, "teacher"), sectionId);
    }

    /** Battle Results Log: completed battles, newest first. */
    @GetMapping("/log")
    public List<BattleRow> log(@RequestHeader(value = AUTH, required = false) String auth,
                               @RequestParam(value = "sectionId", required = false) String sectionId,
                               @RequestParam(value = "limit", required = false) Integer limit) {
        return battles.log(guard.requireRole(auth, "teacher"), sectionId, limit);
    }

    /**
     * Runs random matchmaking for a section today: {sectionId, battleTime?, topic? ("" = random), battleDays?}.
     * Generating again the same day adds a new round. 201 Created.
     */
    @PostMapping("/generate")
    public ResponseEntity<GenerateResult> generate(@RequestHeader(value = AUTH, required = false) String auth,
                                                   @RequestBody GenerateRequest body) {
        GenerateResult r = battles.generate(guard.requireRole(auth, "teacher"), body.sectionId(), body.battleTime(),
                body.topic(), body.battleDays(), body.name());
        return ResponseEntity.status(HttpStatus.CREATED).body(r);
    }

    /** Named battles (one per "Generate"), newest first, each with its matches. */
    @GetMapping("/sets")
    public List<BattleSetDto> sets(@RequestHeader(value = AUTH, required = false) String auth,
                                   @RequestParam(value = "sectionId", required = false) String sectionId,
                                   @RequestParam(value = "limit", required = false) Integer limit) {
        return battles.sets(guard.requireRole(auth, "teacher"), sectionId, limit);
    }

    /** PUT /api/battles/sets/{id} {name?, battleTime?, topic?} — the topic only until someone has played. */
    @PutMapping("/sets/{id}")
    public BattleSetDto updateSet(@RequestHeader(value = AUTH, required = false) String auth,
                                  @PathVariable("id") long id, @RequestBody UpdateSetRequest body) {
        return battles.updateSet(guard.requireRole(auth, "teacher"), id, body);
    }

    /** Repeating battles (each makes a new named battle on its repeat days): active, paused and finalized. */
    @GetMapping("/series")
    public List<SeriesDto> series(@RequestHeader(value = AUTH, required = false) String auth,
                                  @RequestParam(value = "sectionId", required = false) String sectionId) {
        return battles.seriesList(guard.requireRole(auth, "teacher"), sectionId);
    }

    /** POST /api/battles/series/{id}/pause | resume | finalize */
    @PostMapping("/series/{id}/{action}")
    public SeriesDto seriesAction(@RequestHeader(value = AUTH, required = false) String auth,
                                  @PathVariable("id") long id, @PathVariable("action") String action) {
        return battles.seriesAction(guard.requireRole(auth, "teacher"), id, action);
    }

    /** Deletes a named battle and its matches; points from finished matches are given back. */
    @DeleteMapping("/sets/{id}")
    public ResponseEntity<Void> deleteSet(@RequestHeader(value = AUTH, required = false) String auth,
                                          @PathVariable("id") long id) {
        battles.deleteSet(guard.requireRole(auth, "teacher"), id);
        return ResponseEntity.noContent().build();
    }

    // ---------- student ----------

    /** The signed-in student's battles for today. */
    @GetMapping("/me/today")
    public List<BattleRow> myToday(@RequestHeader(value = AUTH, required = false) String auth) {
        return battles.myToday(guard.requireRole(auth, "student"));
    }

    /** The signed-in student's repeating battles: upcoming (active, with next date), paused, recently finalized. */
    @GetMapping("/me/upcoming")
    public List<SeriesDto> myUpcoming(@RequestHeader(value = AUTH, required = false) String auth) {
        return battles.myUpcoming(guard.requireRole(auth, "student"));
    }

    /** Battle + questions. Correct answers are hidden from students until the battle is completed. */
    @GetMapping("/{id}")
    public Map<String, Object> detail(@RequestHeader(value = AUTH, required = false) String auth,
                                      @PathVariable("id") long id) {
        return battles.detail(guard.require(auth), id);
    }

    /** POST /api/battles/{id}/answers  {answers:[{questionId, selected:"A".."D", timeTaken}]} */
    @PostMapping("/{id}/answers")
    public SubmitResponse submit(@RequestHeader(value = AUTH, required = false) String auth,
                                 @PathVariable("id") long id, @RequestBody SubmitAnswersRequest body) {
        return battles.submitAnswers(guard.requireRole(auth, "student"), id, body.answers());
    }
}
