package com.tgwgroup.rearcharge.bridge;

import com.tgwgroup.rearcharge.bridge.IRearLink;

oneway interface IRearConnection {
    void connected(IRearLink link);
}
