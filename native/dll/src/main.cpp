#include "sin30°.h"

// DllMain, Agent_OnAttach and Sin30Attach live in agent.cpp. This translation
// unit only owns the module handle that every other file shares, so a copy of
// the DLL keeps a single place to read its own HMODULE from.
namespace sin30 {
    HMODULE g_self_module = nullptr;
}
