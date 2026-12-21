// Gibt die aktiven Zeiten der alten MongoDB aus, ein JSON-Objekt pro Zeile. Ändert dort nichts.
db.getSiblingDB('discord').getCollection('stammkunden').find().forEach(member => {
    print(JSON.stringify({
        member_id: String(member.member_id),
        member_name: String(member.member_name ?? 'Unbekannt'),
        active_time: String(member.active_time ?? 0) // als Text: je nach Alter Int32, Int64 oder Double
    }));
});
