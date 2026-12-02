package ar.edu.uch.ai;

class AiFailure extends RuntimeException {
    final int status;
    final String code;
    AiFailure(int status, String code, String message) { super(message); this.status = status; this.code = code; }
    static AiFailure unavailable() { return new AiFailure(503, "AI_UNAVAILABLE", "En este momento no puedo procesar tu consulta. Por favor, intentá nuevamente."); }
    static AiFailure invalid() { return new AiFailure(400, "INVALID_REQUEST", "La consulta o el historial exceden los límites permitidos."); }
}
