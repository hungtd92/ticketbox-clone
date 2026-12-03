rootProject.name = "ticketbox-backend"

include(
    "app",
    "platform",
    "contracts",
    "modules:queue",
    "modules:inventory",
    "modules:checkin",
    "core",
    "mock-payment",
    "architecture-tests",
)
