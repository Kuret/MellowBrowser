// Run from the repository root with a trusted checkout of zen-browser/desktop.
// Substitute in-memory Firefox services for session state, window UI and disk.
// The model and applier themselves come directly from the checkout.
import assert from "node:assert/strict";
import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import vm from "node:vm";

const home = "{00000000-0000-4000-8000-000000000001}";
const studio = "{00000000-0000-4000-8000-000000000002}";
const sidebar = {
  lastCollected: 100,
  spaces: [
    {uuid: home, name: "Home", icon: "🏠", theme: {gradient: true, colors: ["#B6A8F0", "#F6D3BE"]}},
    {uuid: studio, name: "Studio", icon: "📷", containerTabId: 2},
  ],
  folders: [
    {id: "guides", workspaceId: home, name: "Guides"},
    {id: "cities", workspaceId: home, parentId: "guides", name: "Cities"},
  ],
  tabs: [
    {id: "home-mail", essential: true}, {id: "office-calendar", essential: true, context: 2},
    {id: "welcome"}, {id: "map", parent: "cities"},
    {id: "train", parent: "routes"}, {id: "bus", parent: "routes"},
    {id: "today", regular: true}, {id: "music", context: 2},
  ].map(tab => ({
    zenSyncId: tab.id, pinned: !tab.regular, zenEssential: !!tab.essential,
    zenWorkspace: tab.essential ? null : tab.context ? studio : home,
    groupId: tab.parent ?? null, userContextId: tab.context ?? 0,
    entries: [{url: "https://" + tab.id + ".example/", title: tab.id}],
  })),
  splitViewData: [{groupId: "routes", tabs: ["train", "bus"], gridType: "grid"}],
};
const identities = [{name: "Studio", userContextId: 2, icon: "briefcase", color: "orange"}];
const setSpaces = list => { sidebar.spaces = list; };

// Represent just enough of a desktop window to exercise existing tabs moving
// between folders. Append first, leaving the final order to Zen's applier.
const elements = new Map();
for (const folder of sidebar.folders) {
  elements.set(folder.id, {
    id: folder.id, label: folder.name, isZenFolder: true,
    get group() { return elements.get(folder.parentId); },
    get tabs() { return sidebar.tabs.filter(t => t.groupId === folder.id).map(t => elements.get(t.zenSyncId)); },
    getAttribute: name => name === "zen-workspace-id" ? folder.workspaceId : null,
    hasAttribute: () => false,
    addTabs(incoming) {
      for (const {tab} of incoming) {
        const last = sidebar.tabs.findLast(t => t.groupId === folder.id);
        tab.groupId = folder.id;
        if (last) elements.get(last.zenSyncId).after(elements.get(tab.zenSyncId));
      }
    },
  });
}
for (const tab of sidebar.tabs) {
  elements.set(tab.zenSyncId, {
    tab, id: tab.zenSyncId, pinned: tab.pinned, _zenPinnedInitialState: {entry: tab.entries[0]},
    get group() { return elements.get(tab.groupId); },
    get parentNode() { return this.group; },
    hasAttribute: name => name === "zen-essential" && tab.zenEssential,
    getAttribute: name => name === "zen-workspace-id" ? tab.zenWorkspace : null,
    removeAttribute: name => assert.equal(name, "zenDefaultUserContextId"),
    compareDocumentPosition(other) { return sidebar.tabs.indexOf(tab) > sidebar.tabs.indexOf(other.tab) ? 2 : 4; },
    after(other) {
      sidebar.tabs.splice(sidebar.tabs.indexOf(other.tab), 1);
      sidebar.tabs.splice(sidebar.tabs.indexOf(tab) + 1, 0, other.tab);
    },
  });
}
const services = {
  ZenSessionStore: {getSidebarData: () => sidebar},
  ContextualIdentityService: {
    getPublicIdentities: () => identities,
    getPublicIdentityFromId: id => identities.find(identity => identity.userContextId == id),
  },
  ZenWindowSync: {
    firstSyncedWindow: {
      gZenWorkspaces: {getWorkspaces: () => sidebar.spaces, propagateWorkspaces: setSpaces},
      gZenWindowSync: {propagateWorkspacesToAllWindows: setSpaces},
      gZenThemePicker: {onWorkspaceChange() {}},
      gZenFolders: {},
      gZenViewSplitter: {
        splitTabs(members, gridType, index, {groupFetchId}) {
          const parent = members[0].group;
          assert.equal(index, -1);
          assert.equal(parent.id, "cities");
          assert.equal(gridType, "grid");
          const tabs = Array.from(members, item => item.id);
          assert.deepEqual(tabs, ["welcome", "map"]);
          const groupId = groupFetchId;
          sidebar.splitViewData.push({groupId, gridType, tabs});
          sidebar.folders.push({id: groupId, splitViewGroup: true, parentId: parent.id});
          for (const member of members) member.tab.groupId = groupId;
          elements.set(groupId, {
            id: groupId, group: parent, tabs: members, parentNode: parent,
            hasAttribute: key => key === "split-view-group",
          });
        },
      },
      document: {getElementById: id => elements.get(id)},
      Node: {DOCUMENT_POSITION_PRECEDING: 2},
      gBrowser: {isTab: item => !!item?.tab, zenHandleTabMove: (_, apply) => apply()},
    },
  },
  SessionSaver: {runDelayed() { sidebar.lastCollected++; }},
  SessionStore: {},
};

function createHash() {
  const hash = crypto.createHash("sha256");
  return {init() {}, update: bytes => hash.update(bytes), finish: () => hash.digest("base64")};
}

const context = vm.createContext({
  console, URLSearchParams, TextEncoder,
  Cc: {"@mozilla.org/security/hash;1": {createInstance: createHash}},
  Ci: {nsICryptoHash: {SHA256: 1}},
  PathUtils: {join: () => "/in-memory"},
  Services: {prefs: {getBoolPref: () => true}},
  ChromeUtils: {
    defineESModuleGetters(target, imports) {
      for (const key of Object.keys(imports)) target[key] = services[key];
    },
  },
});

const xpcom = new vm.SyntheticModule(["XPCOMUtils"], function () {
  this.setExport("XPCOMUtils", {
    defineLazyPreferenceGetter(target, key) { target[key] = key === "syncNormalTabs"; },
  });
}, {context});
const json = new vm.SyntheticModule(["JSONFile"], function () {
  this.setExport("JSONFile", class {
    constructor(options) { this.data = options.dataPostProcessor({}); }
    ensureDataReady() {}
    saveSoon() {}
  });
}, {context});

const read = file => fs.readFileSync(file, "utf8");
const upstream = name => new vm.SourceTextModule(
  read(path.join(process.argv[2], "src/zen/sync", name + ".sys.mjs")), {context},
);
const model = upstream("ZenSpacesSyncModel");
const applier = upstream("ZenSpacesSyncApplier");
const dependencies = {JSONFile: json, XPCOMUtils: xpcom, ZenSpacesSyncModel: model};
for (const module of [model, applier]) {
  await module.link(uri => dependencies[path.basename(uri, ".sys.mjs")]);
  await module.evaluate();
}

function project() {
  const records = model.namespace.ZenSpacesSyncModel.projections();
  // Compare JSON across realms without carrying a VM-specific Object prototype.
  return JSON.parse(JSON.stringify(Array.from(records, ([id, entry]) => ({id, ...entry}))));
}

const before = project();
assert.deepEqual(before, JSON.parse(read("core/src/test/resources/zen-v3.json")));
const changes = JSON.parse(read("core/build/zen-apply.json"));
const records = changes.map(cleartext => ({id: cleartext.id, cleartext}));
const failed = await applier.namespace.ZenSpacesSyncApplier.applyBatch(records);
assert.equal(failed.length, 0);

const expected = new Map([...before, ...changes].map(entry => [entry.id, entry]));
const after = new Map(project().map(entry => [entry.id, entry]));
assert.deepEqual(after.get("layout").data.spaces, [studio, home]);
assert.equal(after.get(home).data.name, "Reading");
assert.equal(after.get(home).data.icon, "📚");
assert.deepEqual(after.get("cities").data.children, ["welcome", "map"]);
assert.equal(after.get("welcome").data.folderId, "cities");
assert.deepEqual(after, expected);
const edits = JSON.parse(read("core/build/zen-edits.json"));
const requests = edits.map(cleartext => ({id: cleartext.id, cleartext}));
assert.equal((await applier.namespace.ZenSpacesSyncApplier.applyBatch(requests)).length, 0);
const result = new Map(project().map(entry => [entry.id, entry]));
const split = edits.find(entry => entry.kind === "split");
assert.deepEqual(result.get("cities").data.children, [split.id]);
assert.equal(result.get(split.id).data.folderId, "cities");
assert.equal(result.get(home).data.theme.gradientColors[1].c, "#D18E8F");
assert.deepEqual(result, new Map([...after, ...edits.map(entry => [entry.id, entry])]));
console.log("Zen round trip passed for %d records, including a new split and a theme edit.", result.size);
