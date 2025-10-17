package es.uni.legacywrapper.controller;

import es.uni.legacywrapper.service.WrapperService;
import es.uni.legacywrapper.model.ProgramDto;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
public class DosboxController {
    private final WrapperService wrapper;

    public DosboxController(WrapperService wrapper) {
        this.wrapper = wrapper;
    }

    @GetMapping("/count")
    public int getCount() throws Exception {
        return wrapper.getRecordCount();
    }

    @GetMapping("/program")
    public ProgramDto getProgramByName(@RequestParam String name) throws Exception {
        return wrapper.findProgramByName(name);
    }

    @GetMapping("/tape")
    public List<ProgramDto> getProgramsByTape(@RequestParam String tape) throws Exception {
        return wrapper.listProgramsByTape(tape);
    }

    // endpoint para arrancar/stop si hace falta
    @PostMapping("/start")
    public String startDosbox(@RequestParam(required = false) String pathToBat) throws Exception {
        wrapper.startDosbox(pathToBat);
        return "started";
    }

    @PostMapping("/stop")
    public String stopDosbox() {
        wrapper.stopDosbox();
        return "stopped";
    }

    @GetMapping("/dosbox")
    public boolean isDosboxRunning() {
        return wrapper.isDosboxRunning();
    }
}
