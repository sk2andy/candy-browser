import Foundation
import CandyShared

@main
struct ToppingStoreMigrationTests {
    @MainActor
    static func main() throws {
        for version in 1...3 {
            try testUnsupportedExclusion(version: version)
        }
        print("Topping store migration v1-v3 passed")
    }

    @MainActor
    private static func testUnsupportedExclusion(version: Int) throws {
        let suite = "candy.test.topping.\(UUID().uuidString)"
        let prefs = UserDefaults(suiteName: suite)!
        defer { prefs.removePersistentDomain(forName: suite) }
        let unsupported = """
        // ==UserScript==
        // @name Legacy
        // @match https://example.com/*
        // @exclude-match https://example.tld/private/*
        // ==/UserScript==
        document.title = "should never run";
        """
        let supported = unsupported.replacingOccurrences(of: "example.tld", with: "example.com")
        let records = [
            StoredTopping(id: "legacy", source: unsupported, enabled: true),
            StoredTopping(id: "other", source: supported, enabled: true)
        ]
        let data = try JSONEncoder().encode(records)
        prefs.set(data, forKey: "candy.ios.toppings.v\(version)")
        let store = ToppingStore(preferences: prefs)
        precondition(store.records().map(\.enabled) == [false, true])
        precondition(store.installations().map(\.record.id) == ["other"])
        do {
            try store.setEnabled(true, id: "legacy")
            preconditionFailure("An unsupported exclusion cannot be enabled")
        } catch ToppingStoreError.invalidScript("invalid_exclude_match") {}
        try store.setEnabled(false, id: "other")
        let reloaded = ToppingStore(preferences: prefs)
        precondition(reloaded.records().first?.source == unsupported)
        precondition(reloaded.installations().isEmpty)
        try reloaded.save(id: "legacy", source: supported)
        precondition(reloaded.installations().map(\.record.id) == ["legacy"])
    }
}
