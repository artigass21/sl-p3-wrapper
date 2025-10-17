package es.uni.legacywrapper.controller;

import es.uni.legacywrapper.model.LegacyUiModel;
import es.uni.legacywrapper.model.ProgramDto;
import es.uni.legacywrapper.service.WrapperService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@Controller
public class UiController {

    private static final Logger LOGGER = LoggerFactory.getLogger(UiController.class);

    private final WrapperService wrapperService;

    public UiController(WrapperService wrapperService) {
        this.wrapperService = wrapperService;
    }

    @GetMapping({ "/", "/home" })
    public String home(Model model) {
        model.addAttribute("state", buildInitialState());
        return "index";
    }

    @PostMapping("/run/count")
    public String runCount(Model model) {
        LegacyUiModel state = buildInitialState();
        try {
            int count = wrapperService.getRecordCount();
            state.setCount(count);
            state.setMessage("Total de programas: " + count);
        } catch (Exception e) {
            LOGGER.error("Error al obtener el recuento", e);
            state.registerError("No se pudo obtener el recuento: " + e.getMessage());
        }
        model.addAttribute("state", state);
        return "index";
    }

    @PostMapping("/run/find")
    public String runFind(@RequestParam("name") String name, Model model) {
        LegacyUiModel state = buildInitialState();
        state.setLastNameQuery(name);
        try {
            ProgramDto program = wrapperService.findProgramByName(name);
            state.setProgram(program);
            state.setMessage("Programa encontrado: " + program.getName());
        } catch (Exception e) {
            LOGGER.error("Error al buscar programa por nombre", e);
            state.registerError("No se pudo obtener el programa: " + e.getMessage());
        }
        model.addAttribute("state", state);
        return "index";
    }

    @PostMapping("/run/find-details")
    public String runFindDetails(@RequestParam("name") String name, Model model) {
        LegacyUiModel state = buildInitialState();
        state.setLastNameQuery(name);
        try {
            ProgramDto program = wrapperService.findProgramDetails(name);
            state.setProgram(program);
            state.setMessage("Detalles del programa encontrado: " + program.getName());
        } catch (Exception e) {
            LOGGER.error("Error al buscar detalles del programa", e);
            state.registerError("No se pudieron obtener los detalles del programa: " + e.getMessage());
        }
        model.addAttribute("state", state);
        return "index";
    }

    @PostMapping("/run/tape")
    public String runTape(@RequestParam("tape") String tape, Model model) {
        LegacyUiModel state = buildInitialState();
        state.setLastTapeQuery(tape);
        try {
            List<ProgramDto> programs = wrapperService.listProgramsByTape(tape);
            state.setPrograms(programs);
            state.setMessage(programs.isEmpty()
                    ? "No se han encontrado programas para la cinta " + tape
                    : "Programas encontrados: " + programs.size());
        } catch (Exception e) {
            LOGGER.error("Error al listar por cinta", e);
            state.registerError("No se pudo listar por cinta: " + e.getMessage());
        }
        model.addAttribute("state", state);
        return "index";
    }

    @PostMapping("/dosbox/start")
    public String startDosbox(@RequestParam(value = "launcher", required = false) String launcher,
            Model model) {
        LegacyUiModel state = buildInitialState();
        try {
            wrapperService.startDosbox(launcher);
            state.setDosboxRunning(true);
            state.setMessage("DOSBox arrancado correctamente");
        } catch (Exception e) {
            LOGGER.error("Error al arrancar DOSBox", e);
            state.registerError("No se pudo arrancar DOSBox: " + e.getMessage());
        }
        model.addAttribute("state", state);
        return "index";
    }

    @PostMapping("/dosbox/stop")
    public String stopDosbox(Model model) {
        LegacyUiModel state = buildInitialState();
        try {
            wrapperService.stopDosbox();
            state.setDosboxRunning(false);
            state.setMessage("DOSBox detenido");
        } catch (Exception e) {
            LOGGER.error("Error al detener DOSBox", e);
            state.registerError("No se pudo detener DOSBox: " + e.getMessage());
        }
        model.addAttribute("state", state);
        return "index";
    }

    @PostMapping("/run/list-all")
    public String runListAll(Model model) {
        LegacyUiModel state = buildInitialState();
        try {
            List<ProgramDto> programs = wrapperService.listAllPrograms();
            state.setPrograms(programs);
            state.setMessage(programs.isEmpty()
                    ? "No se han encontrado juegos."
                    : "Juegos listados: " + programs.size());
        } catch (Exception e) {
            LOGGER.error("Error al listar todos los juegos", e);
            state.registerError("No se pudo sacar la lista de juegos: " + e.getMessage());
        }
        model.addAttribute("state", state);
        return "index";
    }


    private LegacyUiModel buildInitialState() {
        LegacyUiModel state = new LegacyUiModel();
        state.setDosboxRunning(wrapperService.isDosboxRunning());
        return state;
    }
}
