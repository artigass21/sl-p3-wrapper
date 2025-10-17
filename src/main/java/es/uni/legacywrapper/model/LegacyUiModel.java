package es.uni.legacywrapper.model;

import java.util.ArrayList;
import java.util.List;

public class LegacyUiModel {

    private boolean dosboxRunning;
    private Integer count;
    private ProgramDto program;
    private List<ProgramDto> programs = new ArrayList<>();
    private String message;
    private boolean error;
    private String lastNameQuery;
    private String lastTapeQuery;

    public boolean isDosboxRunning() {
        return dosboxRunning;
    }

    public void setDosboxRunning(boolean dosboxRunning) {
        this.dosboxRunning = dosboxRunning;
    }

    public Integer getCount() {
        return count;
    }

    public void setCount(Integer count) {
        this.count = count;
    }

    public ProgramDto getProgram() {
        return program;
    }

    public void setProgram(ProgramDto program) {
        this.program = program;
    }

    public List<ProgramDto> getPrograms() {
        return programs;
    }

    public void setPrograms(List<ProgramDto> programs) {
        this.programs = programs;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
        this.error = false;
    }

    public boolean isError() {
        return error;
    }

    public void setError(boolean error) {
        this.error = error;
    }

    public String getLastNameQuery() {
        return lastNameQuery;
    }

    public void setLastNameQuery(String lastNameQuery) {
        this.lastNameQuery = lastNameQuery;
    }

    public String getLastTapeQuery() {
        return lastTapeQuery;
    }

    public void setLastTapeQuery(String lastTapeQuery) {
        this.lastTapeQuery = lastTapeQuery;
    }

    public void registerError(String message) {
        this.message = message;
        this.error = true;
    }
}
