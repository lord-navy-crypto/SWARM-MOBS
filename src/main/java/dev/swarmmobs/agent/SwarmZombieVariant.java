package dev.swarmmobs.agent;

/** Functional Minecraft-only Zombie variants, implemented as immutable capability profiles. */
public enum SwarmZombieVariant {
    GENERALIST(1.00, 1.00, 1.00, 1.00, 1.00, 1.00),
    SCOUT(1.00, 1.18, 1.28, 1.00, 1.00, 1.35),
    PATHFINDER(1.00, 1.00, 0.95, 1.00, 1.35, 1.10),
    RELAY(1.60, 1.00, 0.90, 1.00, 1.00, 0.90),
    RECOVERY(1.00, 0.95, 0.88, 1.35, 1.00, 0.95);

    private final double communicationRadiusMultiplier;
    private final double targetRadiusMultiplier;
    private final double searchRadiusMultiplier;
    private final double cohesionMultiplier;
    private final double congestionPenaltyMultiplier;
    private final double searchTaskCapabilityMultiplier;

    SwarmZombieVariant(
            double communicationRadiusMultiplier,
            double targetRadiusMultiplier,
            double searchRadiusMultiplier,
            double cohesionMultiplier,
            double congestionPenaltyMultiplier,
            double searchTaskCapabilityMultiplier
    ) {
        this.communicationRadiusMultiplier = communicationRadiusMultiplier;
        this.targetRadiusMultiplier = targetRadiusMultiplier;
        this.searchRadiusMultiplier = searchRadiusMultiplier;
        this.cohesionMultiplier = cohesionMultiplier;
        this.congestionPenaltyMultiplier = congestionPenaltyMultiplier;
        this.searchTaskCapabilityMultiplier = searchTaskCapabilityMultiplier;
    }

    public double communicationRadiusMultiplier() { return communicationRadiusMultiplier; }
    public double targetRadiusMultiplier() { return targetRadiusMultiplier; }
    public double searchRadiusMultiplier() { return searchRadiusMultiplier; }
    public double cohesionMultiplier() { return cohesionMultiplier; }
    public double congestionPenaltyMultiplier() { return congestionPenaltyMultiplier; }
    public double searchTaskCapabilityMultiplier() { return searchTaskCapabilityMultiplier; }
}
